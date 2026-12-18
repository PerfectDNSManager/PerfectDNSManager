#include <jni.h>
#include <poll.h>
#include <sys/eventfd.h>
#include <unistd.h>
#include <cerrno>
#include <unbound.h>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

namespace {
struct Request {
    std::mutex mutex;
    std::condition_variable ready;
    bool done = false;
    std::vector<unsigned char> packet;
};
void answer(void* arg, int error, ub_result* result) {
    auto* request = static_cast<Request*>(arg);
    {
        std::lock_guard<std::mutex> lock(request->mutex);
        if (!error && result && !result->bogus && result->answer_packet &&
            result->answer_len >= 12 && result->answer_len <= 8192) {
            auto* bytes = static_cast<unsigned char*>(result->answer_packet);
            try { request->packet.assign(bytes, bytes + result->answer_len); }
            catch (...) { request->packet.clear(); }
            if (!request->packet.empty()) {
            if (result->secure) request->packet[3] |= 0x20;
            else request->packet[3] &= ~0x20;
            }
        }
        request->done = true;
    }
    if (result) ub_resolve_free(result);
    request->ready.notify_all();
}
struct Engine {
    ub_ctx* ctx = ub_ctx_create();
    int timeoutSeconds = 8;
    std::mutex mutex;
    std::atomic<bool> closed{false};
    // A single writer (close) and a single waiter. Keep the bounded poll as
    // a fallback on devices that cannot allocate the extra descriptor.
    int wake = -1;
    std::thread worker;
    std::unordered_map<int, std::shared_ptr<Request>> pending;
    bool option(const char* name, const char* value) { return ub_ctx_set_option(ctx, name, value) == 0; }
    void start(bool recursive) {
        wake = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
        worker = std::thread([this, recursive] {
            // Warm this context while Android establishes the tunnel. A real
            // query that got here first will already trigger root discovery.
            // No Java worker, request buffer or user retry is held by the prime.
            if (recursive) {
                std::lock_guard<std::mutex> lock(mutex);
                if (!closed.load() && pending.empty()) {
                    int primeId = 0;
                    // Best effort: normal resolution still works if scheduling fails.
                    ub_resolve_async(ctx, ".", 2 /* NS */, 1 /* IN */, nullptr,
                        [](void*, int, ub_result* result) {
                            if (result) ub_resolve_free(result);
                        }, &primeId);
                }
            }
            pollfd fds[] = {{ub_fd(ctx), POLLIN, 0}, {wake, POLLIN, 0}};
            while (!closed.load()) {
                const int events = ::poll(fds, 2, wake < 0 ? 100 : -1);
                if (closed.load()) break;
                if (events < 0 && errno == EINTR) continue;
                if (events < 0 || (fds[0].revents & (POLLERR | POLLHUP | POLLNVAL))) {
                    std::this_thread::sleep_for(std::chrono::milliseconds(100));
                } else if (fds[0].revents & POLLIN) {
                    std::lock_guard<std::mutex> lock(mutex);
                    if (ctx && !closed.load() && ub_poll(ctx)) ub_process(ctx);
                }
            }
        });
    }
    void close() {
        if (closed.exchange(true)) return;
        if (wake >= 0) {
            // eventfd retains the signal even if close races the first poll.
            while (eventfd_write(wake, 1) < 0 && errno == EINTR) {}
        }
        if (worker.joinable()) worker.join();
        if (wake >= 0) { ::close(wake); wake = -1; }
        std::lock_guard<std::mutex> lock(mutex);
        // Stop Unbound's internal worker before releasing any callback arguments.
        if (ctx) { ub_ctx_delete(ctx); ctx = nullptr; }
        for (auto& entry : pending) {
            auto& request = entry.second;
            { std::lock_guard<std::mutex> rlock(request->mutex); request->done = true; }
            request->ready.notify_all();
        }
        pending.clear();
    }
    ~Engine() { close(); }
};
std::mutex registryMutex;
std::unordered_map<jlong, std::shared_ptr<Engine>> registry;
jlong nextId = 1;
std::string text(JNIEnv* env, jstring input) {
    if (!input) return {};
    const char* utf = env->GetStringUTFChars(input, nullptr);
    if (!utf) return {};
    std::string result(utf); env->ReleaseStringUTFChars(input, utf); return result;
}
}
extern "C" JNIEXPORT jlong JNICALL
Java_app_perfectdnsmanager_service_UnboundNative_create(JNIEnv* env, jobject, jobjectArray addresses, jstring ca, jstring anchors, jboolean recursive, jboolean allowIpv6) {
    try {
        if (!addresses) return 0;
        const auto count = env->GetArrayLength(addresses);
        // An empty forward list must NEVER silently enable plaintext recursion.
        if ((recursive && count != 0) || (!recursive && (count < 1 || count > 8))) return 0;
        auto engine = std::make_shared<Engine>();
        if (!engine->ctx) return 0;
        if (!engine->option("verbosity:", "0") || !engine->option("use-syslog:", "no") ||
            !engine->option("log-queries:", "no") || !engine->option("log-replies:", "no") ||
            !engine->option("log-servfail:", "no") || !engine->option("msg-cache-size:", "2m") ||
            !engine->option("rrset-cache-size:", "4m") || !engine->option("key-cache-size:", "1m") ||
            !engine->option("outgoing-num-tcp:", "8") ||
            !engine->option("outgoing-range:", "128") ||
            !engine->option("do-not-query-address:", "192.0.2.0/24") ||
            !engine->option("infra-cache-numhosts:", "512") ||
            !engine->option("do-ip6:", allowIpv6 ? "yes" : "no") ||
            !engine->option("do-udp:", recursive ? "yes" : "no") ||
            !engine->option("do-tcp:", "yes") ||
            !engine->option("qname-minimisation:", "yes") ||
            ub_ctx_add_ta_file(engine->ctx, text(env, anchors).c_str()) != 0 ||
            ub_ctx_async(engine->ctx, 1) != 0) return 0;
        if (recursive) {
            // Built-in root hints, no system resolv.conf, no forwarder or TLS relay.
            // Keep the five dependency levels. Speculate on one missing NS
            // address at the first two levels, resolving the rest on demand.
            if (!engine->option("target-fetch-policy:", "1 1 0 0 0") ||
                ub_ctx_set_fwd(engine->ctx, nullptr) != 0 || ub_ctx_set_tls(engine->ctx, 0) != 0) return 0;
            engine->timeoutSeconds = 20;
        } else if (text(env, ca).empty() || !engine->option("tls-use-sni:", "yes") ||
                   !engine->option("tls-cert-bundle:", text(env, ca).c_str())) return 0;
        for (jsize i = 0; i < count; ++i) {
            auto value = static_cast<jstring>(env->GetObjectArrayElement(addresses, i));
            std::string address = text(env, value); env->DeleteLocalRef(value);
            // Every address must carry a TLS authentication name, never anonymous TLS.
            if (address.empty() || address.size() > 512 || address.find('#') == std::string::npos ||
                address.find_first_not_of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.-:@#") != std::string::npos ||
                ub_ctx_set_fwd(engine->ctx, address.c_str()) != 0) return 0;
        }
        if (!recursive && ub_ctx_set_tls(engine->ctx, 1) != 0) return 0;
        engine->start(recursive);
        std::lock_guard<std::mutex> lock(registryMutex);
        jlong id = nextId++; registry.emplace(id, engine); return id;
    } catch (...) { return 0; }
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_perfectdnsmanager_service_UnboundNative_resolve(JNIEnv* env, jobject, jlong id, jstring domain, jint type) {
    try {
        std::shared_ptr<Engine> engine;
        { std::lock_guard<std::mutex> lock(registryMutex); auto it=registry.find(id); if(it==registry.end()) return nullptr; engine=it->second; }
        std::string name = text(env, domain);
        if (name.empty() || name.size() > 254 || type < 1 || type > 65535) return nullptr;
        auto request = std::make_shared<Request>();
        int requestId = 0;
        {
            std::lock_guard<std::mutex> lock(engine->mutex);
            if (engine->closed.load() || !engine->ctx || engine->pending.size() >= 64) return nullptr;
            if (ub_resolve_async(engine->ctx, name.c_str(), type, 1, request.get(), answer, &requestId) != 0) return nullptr;
            try { engine->pending.emplace(requestId, request); }
            catch (...) { ub_cancel(engine->ctx, requestId); return nullptr; }
        }
        {
            std::unique_lock<std::mutex> lock(request->mutex);
            request->ready.wait_for(lock, std::chrono::seconds(engine->timeoutSeconds), [&] { return request->done; });
        }
        std::vector<unsigned char> packet;
        {
            std::lock_guard<std::mutex> lock(engine->mutex);
            std::lock_guard<std::mutex> rlock(request->mutex);
            if (!request->done && engine->ctx) ub_cancel(engine->ctx, requestId);
            if (!engine->closed.load()) packet = request->packet;
            engine->pending.erase(requestId);
        }
        if (packet.empty()) return nullptr;
        jbyteArray result = env->NewByteArray(static_cast<jsize>(packet.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(packet.size()), reinterpret_cast<jbyte*>(packet.data()));
        return result;
    } catch (...) { return nullptr; }
}
extern "C" JNIEXPORT void JNICALL
Java_app_perfectdnsmanager_service_UnboundNative_destroy(JNIEnv*, jobject, jlong id) {
    std::shared_ptr<Engine> engine;
    { std::lock_guard<std::mutex> lock(registryMutex); auto it=registry.find(id); if(it==registry.end()) return; engine=it->second; registry.erase(it); }
    engine->close();
}
