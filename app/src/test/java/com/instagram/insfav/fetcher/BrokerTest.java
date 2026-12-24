package com.instagram.insfav.fetcher;

import static org.junit.Assert.*;

import android.content.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class BrokerTest {
  Context c;

  @Before
  public void setup() {
    c = RuntimeEnvironment.getApplication();
    // Keep the fixture open across midnight and away from the current CI minute.
    int excludedMinute =
        (java.time.LocalTime.now().getHour() * 60
                + java.time.LocalTime.now().getMinute()
                + 60)
            % 1440;
    int startMinute = (excludedMinute + 1) % 1440;
    SessionState.prefs(c)
        .edit()
        .clear()
        .putInt("minimum", 1)
        .putInt("maximum", 1)
        .putInt("startMinute", startMinute)
        .putInt("endMinute", excludedMinute)
        .commit();
  }

  @Test
  public void viewerPrecedesQueuedBatchAfterSafeBoundaryAndNeverRunsInParallel() throws Exception {
    List<String> order = Collections.synchronizedList(new ArrayList<>());
    AtomicInteger parallel = new AtomicInteger(), peak = new AtomicInteger();
    CountDownLatch inside = new CountDownLatch(1), release = new CountDownLatch(1);
    FetchBroker broker =
        new FetchBroker(
            c,
            full ->
                new ProfileProvider() {
                  public byte[] fetch(String user) throws Failure {
                    int active = parallel.incrementAndGet();
                    peak.accumulateAndGet(active, Math::max);
                    order.add(user);
                    try {
                      if (user.equals("first")) {
                        inside.countDown();
                        release.await(5, TimeUnit.SECONDS);
                      }
                      return new byte[] {1};
                    } catch (InterruptedException e) {
                      throw new Failure("REQUEST_CANCELLED");
                    } finally {
                      parallel.decrementAndGet();
                    }
                  }

                  public void cancel() {
                    release.countDown();
                  }
                },
            new TestTime());
    CompletableFuture<byte[]> first = broker.submit("first", false);
    assertTrue(inside.await(2, TimeUnit.SECONDS));
    CompletableFuture<byte[]> bulk = broker.submit("second", false),
        view = broker.submit("viewer", true);
    release.countDown();
    first.get(5, TimeUnit.SECONDS);
    view.get(5, TimeUnit.SECONDS);
    bulk.get(5, TimeUnit.SECONDS);
    assertEquals(Arrays.asList("first", "viewer", "second"), order);
    assertEquals(1, peak.get());
  }

  @Test
  public void rateLimitCooldownPreventsNextProviderOpening() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    FetchBroker broker =
        new FetchBroker(
            c,
            full ->
                new ProfileProvider() {
                  public byte[] fetch(String u) throws Failure {
                    calls.incrementAndGet();
                    throw new Failure(
                        "RATE_LIMITED", 429, System.currentTimeMillis() + 60000, true);
                  }

                  public void cancel() {}
                },
            new TestTime());
    for (int i = 0; i < 2; i++)
      try {
        broker.submit("example", true).get(3, TimeUnit.SECONDS);
        fail();
      } catch (ExecutionException expected) {
      }
    assertEquals(1, calls.get());
    assertEquals("RATE_LIMITED", SessionState.prefs(c).getString("blocked", ""));
  }

  @Test
  public void closedViewerZeroesAndReleasesRetainedHighResolutionBytes() throws Exception {
    Fetcher.initialize(
        c,
        new Fetcher.Host() {
          public Collection<String> users() {
            return Collections.emptyList();
          }

          public String tree() {
            return "";
          }

          public String directory() {
            return "";
          }

          public long revision() {
            return 0;
          }

          public boolean hasImage(String u) {
            return false;
          }

          public void imageWritten(String u, android.net.Uri uri, String tree) {}
        });
    byte[] data = new byte[] {1, 2, 3};
    java.lang.reflect.Field bytes = Fetcher.class.getDeclaredField("fullBytes"),
        token = Fetcher.class.getDeclaredField("viewerToken");
    bytes.setAccessible(true);
    token.setAccessible(true);
    bytes.set(null, data);
    token.set(null, "token");
    assertEquals(3, Fetcher.full("token").length);
    Fetcher.closeViewer();
    assertArrayEquals(new byte[3], data);
    assertEquals(0, Fetcher.full("token").length);
    assertNull(bytes.get(null));
  }

  @Test
  public void homepageTimeoutCannotGateProfileRetrievalOrResume() throws Exception {
    AtomicInteger checks = new AtomicInteger();
    FetchBroker b =
        new FetchBroker(
            c,
            full ->
                new ProfileProvider() {
                  public void authenticate() throws Failure {
                    checks.incrementAndGet();
                    throw new Failure("WEBVIEW_TIMEOUT");
                  }

                  public byte[] fetch(String user) {
                    return new byte[] {9};
                  }

                  public void cancel() {}
                },
            new TestTime());
    b.beginBatch();
    assertArrayEquals(new byte[] {9}, b.submit("first", false).get(3, TimeUnit.SECONDS));
    b.beginBatch();
    assertArrayEquals(new byte[] {9}, b.submit("second", false).get(3, TimeUnit.SECONDS));
    assertEquals(0, checks.get());
    assertEquals("", SessionState.prefs(c).getString("blocked", ""));
    assertEquals(0, SessionState.prefs(c).getLong("retryAt", 0));
    assertEquals("UNKNOWN", SessionState.evidence(SessionState.prefs(c)));
    b.endBatch();
  }

  @Test
  public void dispatchHonorsLocalScheduleAcrossMidnightAndTimezoneChanges() throws Exception {
    SharedPreferences p = SessionState.prefs(c);
    p.edit().putInt("startMinute", 1320).putInt("endMinute", 360).commit();
    java.util.TimeZone old = java.util.TimeZone.getDefault();
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Istanbul"));
    try {
      java.util.concurrent.atomic.AtomicLong now =
          new java.util.concurrent.atomic.AtomicLong(
              java.time.Instant.parse("2026-10-21T18:59:00Z").toEpochMilli());
      java.util.concurrent.atomic.AtomicInteger calls =
          new java.util.concurrent.atomic.AtomicInteger();
      FetchBroker b =
          new FetchBroker(
              c,
              full ->
                  new ProfileProvider() {
                    public byte[] fetch(String u) {
                      calls.incrementAndGet();
                      return new byte[] {1};
                    }

                    public void cancel() {}
                  },
              new FetchBroker.Time() {
                public long now() {
                  return now.get();
                }

                public void sleep(long m) {
                  now.addAndGet(m);
                  Thread.yield();
                }
              });
      try {
        b.submit("outside", false).get(3, TimeUnit.SECONDS);
        fail();
      } catch (ExecutionException expected) {
      }
      assertEquals(0, calls.get());
      now.set(java.time.Instant.parse("2026-10-21T19:00:00Z").toEpochMilli());
      b.submit("night", false).get(3, TimeUnit.SECONDS);
      assertEquals(1, calls.get());
      now.set(java.time.Instant.parse("2026-10-22T03:00:00Z").toEpochMilli());
      try {
        b.submit("end", false).get(3, TimeUnit.SECONDS);
        fail();
      } catch (ExecutionException expected) {
      }
      assertEquals(1, calls.get());
      java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
      b.submit("new_zone", false).get(3, TimeUnit.SECONDS);
      assertEquals(2, calls.get());
      b.cancelAll();
    } finally {
      java.util.TimeZone.setDefault(old);
    }
  }

  @Test
  public void eachBatchStartsProfilesDirectlyEvenWithReusedProvider() throws Exception {
    AtomicInteger authenticated = new AtomicInteger(), opened = new AtomicInteger();
    List<String> order = Collections.synchronizedList(new ArrayList<>());
    FetchBroker b =
        new FetchBroker(
            c,
            full -> {
              opened.incrementAndGet();
              return new ProfileProvider() {
                public void authenticate() {
                  authenticated.incrementAndGet();
                  order.add("auth");
                }

                public byte[] fetch(String u) {
                  order.add(u);
                  return new byte[] {1};
                }

                public void cancel() {}
              };
            },
            new TestTime());
    b.beginBatch();
    b.submit("first", false).get(3, TimeUnit.SECONDS);
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (!b.active.isEmpty() && System.nanoTime() < end) Thread.yield();
    assertTrue(b.active.isEmpty());
    b.beginBatch();
    b.submit("second", false).get(3, TimeUnit.SECONDS);
    assertEquals(Arrays.asList("first", "second"), order);
    assertEquals(0, authenticated.get());
    assertEquals(1, opened.get());
    b.endBatch();
  }

  @Test
  public void pauseDuringProfileSetupCancelsAndResumeUsesFreshProvider() throws Exception {
    CountDownLatch settingUp = new CountDownLatch(1);
    AtomicInteger profiles = new AtomicInteger(), opened = new AtomicInteger();
    FetchBroker b =
        new FetchBroker(
            c,
            full -> {
              boolean wait = opened.incrementAndGet() == 1;
              return new ProfileProvider() {
                public byte[] fetch(String user) throws Failure {
                  if (wait) {
                    settingUp.countDown();
                    try {
                      new CountDownLatch(1).await();
                    } catch (InterruptedException e) {
                      throw new Failure("REQUEST_CANCELLED");
                    }
                  }
                  profiles.incrementAndGet();
                  return new byte[] {1};
                }

                public void cancel() {}
              };
            },
            new TestTime());
    b.beginBatch();
    CompletableFuture<byte[]> first = b.submit("first", false);
    assertTrue(settingUp.await(3, TimeUnit.SECONDS));
    b.cancelBulk();
    assertTrue(first.isCancelled());
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (!b.active.isEmpty() && System.nanoTime() < end) Thread.yield();
    assertTrue(b.active.isEmpty());
    assertEquals(0, profiles.get());
    b.beginBatch();
    assertArrayEquals(new byte[] {1}, b.submit("next", false).get(3, TimeUnit.SECONDS));
    assertEquals(2, opened.get());
    assertEquals(1, profiles.get());
    b.endBatch();
  }

  @Test(timeout = 10000)
  public void fiveWorkersExposeAndFinishTheirConfiguredWaitWithoutAnAttemptLimit()
      throws Exception {
    long began = System.currentTimeMillis();
    AtomicLong now = new AtomicLong(began);
    SharedPreferences p = SessionState.prefs(c);
    p.edit().putInt("minimum", 25).putInt("maximum", 25).commit();
    for (int slot = 0; slot < 5; slot++) WorkerPacing.reserve(p, slot, began, RunPolicy.read(p));
    CountDownLatch five = new CountDownLatch(5), release = new CountDownLatch(1);
    AtomicInteger calls = new AtomicInteger();
    FetchBroker b =
        new FetchBroker(
            c,
            full ->
                new ProfileProvider() {
                  public byte[] fetch(String u) throws Failure {
                    calls.incrementAndGet();
                    five.countDown();
                    try {
                      release.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                      throw new Failure("REQUEST_CANCELLED");
                    }
                    return new byte[] {1};
                  }

                  public void cancel() {}
                },
            new FetchBroker.Time() {
              public long now() {
                return now.get();
              }

              public void sleep(long m) throws InterruptedException {
                Thread.sleep(5);
              }
            });
    b.limit = 5;
    java.util.List<CompletableFuture<byte[]>> fs = new ArrayList<>();
    for (int i = 0; i < 5; i++) fs.add(b.submit("wait" + i, false));
    assertEquals(began + 25000, b.nextDispatchAt());
    assertEquals(0, calls.get());
    now.set(began + 25000);
    assertTrue(five.await(3, TimeUnit.SECONDS));
    assertEquals(5, calls.get());
    assertEquals(0, b.nextDispatchAt());
    release.countDown();
    for (CompletableFuture<byte[]> f : fs) f.get(3, TimeUnit.SECONDS);
    CompletableFuture<byte[]> sixth = b.submit("sixth", false);
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (b.active.size() > 0 && System.nanoTime() < end) Thread.yield();
    assertEquals(began + 50000, b.nextDispatchAt());
    now.set(began + 50000);
    sixth.get(3, TimeUnit.SECONDS);
    assertEquals(6, calls.get());
    b.cancelAll();
  }
}
