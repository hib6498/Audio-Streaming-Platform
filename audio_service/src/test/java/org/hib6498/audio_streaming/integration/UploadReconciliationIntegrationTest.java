package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.hib6498.audio_streaming.upload.UploadReconciliation;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Nothing may stay half-way. Each test starts a real upload, breaks it the way a crash or a lost
 * message would, makes it look old, and runs the reconciliation by hand (the scheduled run is every
 * five minutes). Only the end state is asserted: the scheduled job of another cached test context
 * may get there first, and doing the same thing twice is the point.
 */
class UploadReconciliationIntegrationTest extends AbstractIntegrationTest {
  private static final long ADA = 2301;

  @Autowired UploadReconciliation reconciliation;
  @Autowired JdbcTemplate jdbc;

  private String ada;

  @BeforeEach
  void signIn() {
    seedUser(ADA, "ada_reconcile", "Ada Reconcile");
    ada = token(ADA);
  }

  /** Started, uploaded and completed; the real job has been taken off the queue. */
  private long completedUpload() {
    byte[] original = randomBytes(2048);
    JsonNode upload = startUpload(ada, "Stuck", original.length).json();
    long trackId = upload.get("trackId").asLong();
    long uploadId = upload.get("uploadId").asLong();
    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    assertThat(api.postEmpty("/uploads/" + uploadId + "/complete", ada).status()).isEqualTo(202);
    assertThat(jobsFor(trackId)).hasSize(1);
    return trackId;
  }

  private void makeOverdue(long trackId) {
    jdbc.update(
        "UPDATE storage_status SET completed_at = now() - interval '2 hours' WHERE track_id = ?",
        trackId);
  }

  private Boolean settled(long trackId) {
    return jdbc.queryForObject(
        "SELECT settled_at IS NOT NULL FROM storage_status WHERE track_id = ?",
        Boolean.class,
        trackId);
  }

  @Test
  void an_answer_that_was_lost_is_recovered_from_the_stored_result() {
    long trackId = completedUpload();
    // The worker finished and stored its result; its answer never arrived.
    s3.putObject(
        PutObjectRequest.builder()
            .bucket(TRACK_BUCKET)
            .key("tracks/" + trackId + "/audio.ogg")
            .contentType("audio/ogg")
            .build(),
        RequestBody.fromBytes(randomBytes(1000)));
    makeOverdue(trackId);

    reconciliation.sweepStuckEncodings();

    awaitTrackStatus(ada, trackId, "READY");
    await().atMost(Duration.ofSeconds(10)).until(() -> settled(trackId));
  }

  @Test
  void a_job_that_got_lost_is_sent_again_and_its_answer_settles_the_upload() {
    long trackId = completedUpload();
    makeOverdue(trackId); // no answer, nothing stored, the source is still there

    reconciliation.sweepStuckEncodings();

    List<TrackProcessEvent> again = jobsFor(trackId);
    assertThat(again).as("the job is sent once more").hasSize(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT redispatches FROM storage_status WHERE track_id = ?",
                Integer.class,
                trackId))
        .isEqualTo(1);
    assertThat(api.get("/tracks/" + trackId, ada).json().get("status").asText())
        .isEqualTo("ENCODING");

    workerSucceeds(again.get(0), randomBytes(1000));

    awaitTrackStatus(ada, trackId, "READY");
    await().atMost(Duration.ofSeconds(10)).until(() -> settled(trackId));
  }

  @Test
  void an_upload_that_is_not_overdue_is_left_alone() {
    long trackId = completedUpload();

    reconciliation.sweepStuckEncodings();

    assertThat(
            jdbc.queryForObject(
                "SELECT redispatches FROM storage_status WHERE track_id = ?",
                Integer.class,
                trackId))
        .isZero();
    assertThat(api.get("/tracks/" + trackId, ada).json().get("status").asText())
        .isEqualTo("ENCODING");
  }

  @Test
  void a_track_whose_file_is_gone_is_failed_with_a_reason() {
    long trackId = completedUpload();
    s3.deleteObject(
        DeleteObjectRequest.builder()
            .bucket(TRACK_BUCKET)
            .key("uploads/" + trackId + "/source")
            .build());
    makeOverdue(trackId);

    reconciliation.sweepStuckEncodings();

    awaitTrackStatus(ada, trackId, "FAILED");
    Reply owner = api.get("/tracks/" + trackId, ada);
    assertThat(owner.json().get("failureReason").asText()).contains("lost");
    await().atMost(Duration.ofSeconds(10)).until(() -> settled(trackId));
  }

  @Test
  void an_abandoned_draft_is_removed_with_what_the_client_managed_to_upload() {
    byte[] original = randomBytes(1024);
    JsonNode upload = startUpload(ada, "Abandoned", original.length).json();
    long trackId = upload.get("trackId").asLong();
    assertThat(sendToStorage(upload, original)).isEqualTo(200); // uploaded, never completed
    jdbc.update(
        "UPDATE storage_status SET expires_at = now() - interval '2 days' WHERE track_id = ?",
        trackId);

    reconciliation.discardAbandonedUploads();

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(
            () -> assertProblem(api.get("/tracks/" + trackId, ada), 404, "TRACK_NOT_FOUND"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM storage_status WHERE track_id = ?", Long.class, trackId))
        .isZero();
    assertThat(storedKeys(TRACK_BUCKET, "uploads/" + trackId)).isEmpty();
  }

  @Test
  void a_draft_whose_upload_window_is_still_recent_is_kept() {
    JsonNode upload = startUpload(ada, "Recent", 100).json();
    long trackId = upload.get("trackId").asLong();
    jdbc.update(
        "UPDATE storage_status SET expires_at = now() - interval '1 hour' WHERE track_id = ?",
        trackId);

    reconciliation.discardAbandonedUploads();

    assertThat(api.get("/tracks/" + trackId, ada).status()).isEqualTo(200);
  }
}
