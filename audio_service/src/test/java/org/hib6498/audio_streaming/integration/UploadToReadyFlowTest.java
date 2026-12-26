package org.hib6498.audio_streaming.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.hib6498.audio_streaming.integration.ApiClient.Reply;
import org.hib6498.audio_streaming.upload.events.TrackProcessEvent;
import org.hib6498.audio_streaming.upload.events.TrackProcessingCompleteEvent;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Upload -> complete -> transcode -> READY or FAILED, as seen through the public API. */
class UploadToReadyFlowTest extends AbstractIntegrationTest {
  private static final long ADA = 2001;

  private String ada;

  @org.junit.jupiter.api.BeforeEach
  void signIn() {
    seedUser(ADA, "ada_flow", "Ada Flow");
    ada = token(ADA);
  }

  @Test
  void a_track_goes_from_upload_to_playable() {
    byte[] original = randomBytes(4096);
    byte[] transcoded = randomBytes(1500);

    // 1. start the upload
    Reply created = startUpload(ada, "Night Drive", original.length);
    assertThat(created.status()).as(created.text()).isEqualTo(201);
    JsonNode upload = created.json();
    long uploadId = upload.get("uploadId").asLong();
    long trackId = upload.get("trackId").asLong();
    assertThat(created.headers().getLocation().getPath()).isEqualTo("/api/v1/uploads/" + uploadId);
    assertThat(upload.get("method").asString()).isEqualTo("PUT");
    assertThat(upload.get("headers").get("Content-Type").asString()).isEqualTo("audio/mpeg");

    Reply status = api.get("/uploads/" + uploadId, ada);
    assertThat(status.status()).isEqualTo(200);
    assertThat(status.json().get("status").asString()).isEqualTo("PENDING");
    assertThat(status.json().get("trackStatus").asString()).isEqualTo("DRAFT");

    // 2. a draft is the owner's secret
    Reply ownerView = api.get("/tracks/" + trackId, ada);
    assertThat(ownerView.status()).isEqualTo(200);
    assertThat(ownerView.json().get("status").asString()).isEqualTo("DRAFT");
    assertProblem(api.get("/tracks/" + trackId, null), 404, "TRACK_NOT_FOUND");

    // 3. the browser sends the file straight to storage
    assertThat(sendToStorage(upload, original)).isEqualTo(200);

    // 4. complete, twice: still one job
    Reply first = api.postEmpty("/uploads/" + uploadId + "/complete", ada);
    assertThat(first.status()).isEqualTo(202);
    assertThat(first.json().get("trackId").asLong()).isEqualTo(trackId);
    assertThat(first.json().get("status").asString()).isEqualTo("ENCODING");
    Reply second = api.postEmpty("/uploads/" + uploadId + "/complete", ada);
    assertThat(second.status()).isEqualTo(202);
    assertThat(second.json().get("status").asString()).isEqualTo("ENCODING");

    List<TrackProcessEvent> jobs = jobsFor(trackId);
    assertThat(jobs).as("completing twice must queue exactly one transcode job").hasSize(1);
    assertThat(jobs.get(0).s3Key()).isEqualTo("uploads/" + trackId + "/source");
    assertThat(jobs.get(0).outputKey()).isEqualTo("tracks/" + trackId + "/audio.ogg");

    assertThat(api.get("/uploads/" + uploadId, ada).json().get("status").asString())
        .isEqualTo("COMPLETED");

    // 5. while encoding: visible to the owner only
    assertThat(api.get("/tracks/" + trackId, ada).json().get("status").asString())
        .isEqualTo("ENCODING");
    assertProblem(api.get("/tracks/" + trackId, null), 404, "TRACK_NOT_FOUND");
    assertProblem(api.get("/tracks/" + trackId + "/stream-url", ada), 409, "TRACK_NOT_READY");

    // 6. the worker finishes
    workerSucceeds(jobs.get(0), transcoded);
    awaitTrackStatus(ada, trackId, "READY");

    // 7. now everybody can see and play it
    Reply published = api.get("/tracks/" + trackId, null);
    assertThat(published.status()).isEqualTo(200);
    assertThat(published.json().get("status").asString()).isEqualTo("READY");
    assertThat(published.json().get("failureReason").isNull()).isTrue();
    assertThat(published.json().get("owner").get("userId").asLong()).isEqualTo(ADA);

    JsonNode listed = api.get("/tracks?size=100", null).json();
    assertThat(listed.get("items").findValuesAsString("trackId")).contains(String.valueOf(trackId));

    Reply stream = api.get("/tracks/" + trackId + "/stream-url", null);
    assertThat(stream.status()).isEqualTo(200);
    assertThat(download(stream.json().get("url").asString())).isEqualTo(transcoded);
  }

  @Test
  void completing_before_the_file_arrived_is_refused_and_can_be_retried() {
    byte[] original = randomBytes(1024);
    JsonNode upload = startUpload(ada, "Late file", original.length).json();
    long uploadId = upload.get("uploadId").asLong();
    long trackId = upload.get("trackId").asLong();

    // the client says it is done, but nothing was uploaded
    assertProblem(
        api.postEmpty("/uploads/" + uploadId + "/complete", ada), 409, "UPLOAD_OBJECT_MISSING");
    assertThat(api.get("/uploads/" + uploadId, ada).json().get("status").asString())
        .isEqualTo("PENDING");
    assertThat(api.get("/tracks/" + trackId, ada).json().get("status").asString())
        .isEqualTo("DRAFT");

    // it finishes the upload and tries again
    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    Reply completed = api.postEmpty("/uploads/" + uploadId + "/complete", ada);
    assertThat(completed.status()).as(completed.text()).isEqualTo(202);
    assertThat(jobsFor(trackId)).hasSize(1);
  }

  @Test
  void a_failed_transcode_is_reported_to_the_owner_only() {
    byte[] original = randomBytes(1024);
    JsonNode upload = startUpload(ada, "Broken file", original.length).json();
    long uploadId = upload.get("uploadId").asLong();
    long trackId = upload.get("trackId").asLong();
    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    assertThat(api.postEmpty("/uploads/" + uploadId + "/complete", ada).status()).isEqualTo(202);
    TrackProcessEvent job = jobsFor(trackId).get(0);

    workerFails(job, "ffmpeg exited with code 1");
    awaitTrackStatus(ada, trackId, "FAILED");

    Reply ownerView = api.get("/tracks/" + trackId, ada);
    assertThat(ownerView.json().get("failureReason").asString())
        .isEqualTo("ffmpeg exited with code 1");
    assertProblem(api.get("/tracks/" + trackId, null), 404, "TRACK_NOT_FOUND");
    assertProblem(api.get("/tracks/" + trackId + "/stream-url", ada), 409, "TRACK_NOT_READY");

    Reply mine = api.get("/me/tracks?status=FAILED&size=100", ada);
    assertThat(mine.status()).isEqualTo(200);
    assertThat(mine.json().get("items").findValuesAsString("trackId"))
        .contains(String.valueOf(trackId));
  }

  @Test
  void a_late_failure_never_downgrades_a_ready_track() {
    long trackId = publishTrack(ada, "Already ready");

    workerFails(new TrackProcessEvent(trackId, null, null, null), "late duplicate failure");
    sleep(2000);

    Reply track = api.get("/tracks/" + trackId, null);
    assertThat(track.status()).isEqualTo(200);
    assertThat(track.json().get("status").asString()).isEqualTo("READY");
    assertThat(track.json().get("failureReason").isNull()).isTrue();
  }

  @Test
  void the_id_of_the_request_follows_the_job_to_the_queue() {
    byte[] original = randomBytes(1024);
    JsonNode upload = startUpload(ada, "Traced", original.length).json();
    long trackId = upload.get("trackId").asLong();
    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    org.springframework.http.HttpHeaders extra = new org.springframework.http.HttpHeaders();
    extra.add("X-Correlation-Id", "flow-req-1");

    Reply completed =
        api.send(
            org.springframework.http.HttpMethod.POST,
            "/uploads/" + upload.get("uploadId").asLong() + "/complete",
            ada,
            null,
            null,
            extra);

    assertThat(completed.status()).isEqualTo(202);
    assertThat(completed.headers().getFirst("X-Correlation-Id")).isEqualTo("flow-req-1");
    Message job = null;
    long deadline = System.currentTimeMillis() + 15_000;
    while (job == null && System.currentTimeMillis() < deadline) {
      Message candidate = rabbit.receive(JOBS_QUEUE, 500);
      if (candidate != null && bodyMentionsTrack(candidate, trackId)) job = candidate;
    }
    assertThat(job).as("the job should reach the queue").isNotNull();
    assertThat(job.getMessageProperties().getCorrelationId()).isEqualTo("flow-req-1");
  }

  @Test
  void a_request_without_an_id_is_given_one() {
    Reply reply = api.get("/tracks?size=1", null);

    assertThat(reply.headers().getFirst("X-Correlation-Id")).isNotBlank();
  }

  private static boolean bodyMentionsTrack(Message message, long trackId) {
    try {
      return JSON.readTree(message.getBody()).path("trackId").asLong() == trackId;
    } catch (JacksonException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void a_result_delivered_twice_leaves_the_track_exactly_as_it_was() {
    long trackId = publishTrack(ada, "Delivered twice");
    JsonNode before = api.get("/tracks/" + trackId, null).json();

    TrackProcessingCompleteEvent repeat =
        new TrackProcessingCompleteEvent(
            trackId, "tracks/" + trackId + "/audio.ogg", "SUCCESS", null, null);
    rabbit.convertAndSend(RESULTS_QUEUE, repeat);
    rabbit.convertAndSend(RESULTS_QUEUE, repeat);
    sleep(2000);

    Reply after = api.get("/tracks/" + trackId, null);
    assertThat(after.status()).isEqualTo(200);
    assertThat(after.json()).isEqualTo(before);
    assertThat(rabbit.receive("track.transcode.complete.dlq", 500))
        .as("a repeat is not an error: it must not be dead-lettered")
        .isNull();
  }

  @Test
  void a_result_that_can_never_succeed_goes_to_the_dead_letter_queue_and_changes_nothing() {
    byte[] original = randomBytes(512);
    JsonNode upload = startUpload(ada, "Poison", original.length).json();
    long trackId = upload.get("trackId").asLong();
    assertThat(sendToStorage(upload, original)).isEqualTo(200);
    api.postEmpty("/uploads/" + upload.get("uploadId").asLong() + "/complete", ada);
    jobsFor(trackId);

    rabbit.convertAndSend(
        RESULTS_QUEUE,
        new TrackProcessingCompleteEvent(trackId, null, "SOMETHING_ELSE", null, null));

    Message dead = rabbit.receive("track.transcode.complete.dlq", 15_000);
    assertThat(dead)
        .as("the poison message should be dead-lettered, not retried forever")
        .isNotNull();
    assertThat(api.get("/tracks/" + trackId, ada).json().get("status").asString())
        .isEqualTo("ENCODING");
  }

  @Test
  void a_result_for_a_track_that_no_longer_exists_is_dropped_quietly() {
    rabbit.convertAndSend(
        RESULTS_QUEUE,
        new TrackProcessingCompleteEvent(987654321L, "tracks/x/audio.ogg", "SUCCESS", null, null));

    // The service stays healthy and keeps consuming: a later real track still becomes READY.
    long trackId = publishTrack(ada, "After the ghost");
    assertThat(api.get("/tracks/" + trackId, null).status()).isEqualTo(200);
  }
}
