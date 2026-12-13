package org.hib6498.audio_streaming.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.hib6498.audio_streaming.exceptions.AuthUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The job around the backfill: it never throws, never overlaps itself, and honours its switch. */
class UserBackfillJobTest {

  private final UserBackfill backfill = mock(UserBackfill.class);
  private UserBackfillJob job;

  @AfterEach
  void stop() {
    if (job != null) job.stop();
  }

  @Test
  void an_outage_is_swallowed_so_the_schedule_goes_on() {
    job = new UserBackfillJob(backfill, true);
    when(backfill.run()).thenThrow(new AuthUnavailableException("down"));

    job.runOnce(); // must not throw

    verify(backfill).run();
  }

  @Test
  void any_other_failure_is_swallowed_too() {
    job = new UserBackfillJob(backfill, true);
    when(backfill.run()).thenThrow(new IllegalStateException("bug"));

    job.runOnce();

    verify(backfill).run();
  }

  @Test
  void starting_up_runs_the_backfill_in_the_background_when_it_is_switched_on() {
    job = new UserBackfillJob(backfill, true);
    when(backfill.run()).thenReturn(new UserBackfill.Result(0, 0, 0));

    job.onStartup();

    verify(backfill, timeout(5000)).run();
  }

  @Test
  void starting_up_does_nothing_when_it_is_switched_off() throws InterruptedException {
    job = new UserBackfillJob(backfill, false);

    job.onStartup();
    Thread.sleep(200);

    verify(backfill, never()).run();
  }

  @Test
  void a_run_that_is_still_going_is_not_started_a_second_time() throws InterruptedException {
    job = new UserBackfillJob(backfill, true);
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger runs = new AtomicInteger();
    doAnswer(
            call -> {
              runs.incrementAndGet();
              started.countDown();
              release.await();
              return new UserBackfill.Result(0, 0, 0);
            })
        .when(backfill)
        .run();

    assertThat(job.trigger()).isTrue();
    assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    assertThat(job.trigger()).as("the first run has not finished").isFalse();

    release.countDown();
    await().atMost(Duration.ofSeconds(5)).until(job::trigger); // free again once it finished
    assertThat(runs.get()).isGreaterThanOrEqualTo(1);
  }
}
