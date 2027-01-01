import java.io.IOException;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;

/** Isolated experiment, not an application adapter. Real OkHttp callStart, no proceed(). */
final class Window {
    record Plan(String name, int gap, int... replies) {}
    static final List<Plan> plans = List.of(
        new Plan("zero", 0, 503), new Plan("one", 1, 503, 200), new Plan("fail", 1, 503, 503),
        new Plan("two", 2, 503, 503, 200), new Plan("remaining", 1, 503, 503, 200));
    final Plan plan;
    final String cut;
    final StringBuffer log = new StringBuffer();
    final CountDownLatch reached = new CountDownLatch(1), release = new CountDownLatch(1);
    final ExecutorService io = Executors.newSingleThreadExecutor();
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final AtomicInteger dns = new AtomicInteger();
    final ConcurrentMap<String, Call> calls = new ConcurrentHashMap<>();
    final OkHttpClient client;
    final Turn a = new Turn(), b = new Turn();

    static void await(CountDownLatch latch) {
        try {
            if (!latch.await(8, TimeUnit.SECONDS)) throw new AssertionError("missing rendezvous");
        } catch (InterruptedException e) { throw new AssertionError(e); }
    }
    void event(String s) { log.append(" " + s); }
    boolean at(String point, int n) { return cut.equals(point) && n == plan.gap + 1; }
    void pause(String point, int n) {
        if (at(point, n)) { reached.countDown(); await(release); }
    }
    static String id(Call c) { return c.request().tag(String.class); }
    String checked(Call c) {
        if (calls.get(id(c)) != c) throw new AssertionError("different call");
        return id(c);
    }
    Window(Plan p, String point) {
        plan = p;
        cut = point;
        client = new OkHttpClient.Builder().dispatcher(new Dispatcher(io)).proxy(Proxy.NO_PROXY)
            .dns(host -> { dns.incrementAndGet(); throw new UnknownHostException(); })
            .eventListenerFactory(c -> {
                Turn turn = id(c).equals("B") ? b : a;
                if (!Thread.holdsLock(turn) || calls.putIfAbsent(id(c), c) != null) throw new AssertionError();
                event("N" + id(c));
                return new EventListener() {
                    @Override public void callStart(Call c) {
                        if (!Thread.holdsLock(turn) || turn.registered != c || turn.sealed) throw new AssertionError();
                        event("S" + checked(c));
                    }
                    @Override public void canceled(Call c) { event("C" + checked(c)); }
                    @Override public void callEnd(Call c) { event("E" + checked(c)); }
                    @Override public void callFailed(Call c, IOException e) { event("E" + checked(c) + "!"); }
                };
            })
            .addInterceptor(chain -> {
                String key = checked(chain.call());
                event("H" + key);
                int n = key.equals("B") ? 0 : Integer.parseInt(key);
                pause("hit", n);
                // Inject a prospective old write separately from OkHttp's terminal callback.
                if (at("started", n) || at("overlap", n) || at("hit", n)) a.publish("During");
                int status = n == 0 ? 200 : p.replies[n - 1];
                return new Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                    .message("fixture").code(status).body(ResponseBody.create("", null)).build();
            }).build();
    }

    // Prospective synchronization contract. Each turn owns its fence, call and result slot.
    final class Turn {
        boolean sealed, retired;
        Call registered;
        int answers;
        void stop() {
            Call target;
            synchronized (this) {
                if (sealed || retired) { event("staleStop"); return; }
                sealed = true;
                event("F");
                target = registered;
            }
            if (target != null) target.cancel();
            event("K");
        }
        synchronized void publish(String key) {
            if (sealed || retired) { event("drop" + key); return; }
            event("answer" + key);
            answers++;
        }
        synchronized void retire() {
            if (registered != null) throw new AssertionError("unsettled call");
            retired = true;
            event("I");
        }
        int attempt(int n) throws Exception {
            String key = n == 0 ? "B" : Integer.toString(n);
            Request req = new Request.Builder().url("https://example.invalid/").tag(String.class, key).build();
            Call c;
            synchronized (this) {
                if (retired) { event("staleStart"); return -1; }
                if (sealed) return -1;
                c = client.newCall(req);
            }
            pause("made", n);
            boolean allowed;
            synchronized (this) {
                allowed = !sealed;
                if (allowed) { registered = c; event("R" + checked(c)); }
            }
            if (!allowed) { c.cancel(); return -1; }
            pause("registered", n);
            if (n == 0) { a.stop(); a.publish("Late"); a.attempt(4); }
            // Test-only latch delays the executor, not enqueue/callStart, until K.
            if (at("started", n) || at("overlap", n)) io.execute(() -> await(releaseAfterStop));
            CompletableFuture<Integer> last = new CompletableFuture<>();
            synchronized (this) {
                if (sealed) { registered = null; return -1; }
                pause("overlap", n); // Injection only: T during the indivisible local handoff.
                c.enqueue(new Callback() {
                    private void end(Call c, int status) {
                        event("Y" + checked(c) + ":" + status);
                        last.complete(status);
                    }
                    public void onFailure(Call c, IOException e) {
                        if (c.isCanceled()) end(c, -1); else last.completeExceptionally(e);
                    }
                    public void onResponse(Call c, Response r) { try (r) { end(c, r.code()); } }
                });
            }
            pause("started", n);
            int status = last.get(8, TimeUnit.SECONDS);
            synchronized (this) { registered = null; }
            if (status == 200) publish(key);
            return status;
        }
    }
    final CountDownLatch releaseAfterStop = new CountDownLatch(1);

    void run() throws Exception {
        try {
            event("storedA");
            Future<?> old = worker.submit(() -> {
                for (int n = 1; n <= plan.replies.length; n++) {
                    if (n > 1) {
                        event("W" + (n - 1));
                        pause("wait", n);
                        event("U" + (n - 1));
                        pause("awake", n);
                    }
                    if (a.attempt(n) != 503) break;
                }
                return null;
            });
            if (!cut.equals("go")) {
                await(reached);
                event("T");
                if (cut.equals("overlap")) release.countDown();
                a.stop();
                releaseAfterStop.countDown();
                release.countDown();
            }
            old.get(10, TimeUnit.SECONDS);
            io.submit(() -> {}).get(5, TimeUnit.SECONDS); // drain completion before retiring A
            a.retire();
            event("J");
            event("explicitB");
            event("storedB");
            b.attempt(0);
            io.submit(() -> {}).get(5, TimeUnit.SECONDS);
            if (dns.get() != 0 || client.dispatcher().runningCallsCount() != 0) throw new AssertionError();
            event("totals:" + a.answers + ":" + b.answers);
            System.out.println(plan.name + "/" + cut + log);
        } finally {
            release.countDown(); releaseAfterStop.countDown();
            worker.shutdownNow(); io.shutdownNow();
        }
    }
    public static void main(String[] args) throws Exception {
        for (Plan p : plans) {
            new Window(p, "go").run();
            if (p.gap > 0) for (String cut : List.of("wait", "awake", "made", "registered", "started", "hit", "overlap"))
                new Window(p, cut).run();
        }
    }
}
