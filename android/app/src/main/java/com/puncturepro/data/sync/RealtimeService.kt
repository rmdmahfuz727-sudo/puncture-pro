package com.puncturepro.data.sync

import com.puncturepro.data.remote.SupabaseClient
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Listens on Supabase Realtime for changes in any shop table and triggers a
 * local sync. Silently reconnects; failure here never blocks the app because
 * polling sync + local writes still run.
 */
@Singleton
class RealtimeService @Inject constructor(
    private val api: SupabaseClient,
    private val sync: SyncManager,
    private val http: HttpClient,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val tables = listOf(
        "sales", "sale_items", "payments", "expenses", "products", "services", "customers",
        "inventory_movements", "notifications", "profiles", "businesses", "audit_logs",
    )

    fun start() {
        if (job != null) return
        job = scope.launch { runLoop() }
    }

    suspend fun stop() {
        job?.cancelAndJoin()
        job = null
    }

    private suspend fun runLoop() {
        while (scope.isActive) {
            try {
                val session = api.ensureFreshSession() ?: return
                val base = api.config.host
                    .replaceFirst("https://", "wss://")
                    .replaceFirst("http://", "ws://")
                val token = session.accessToken
                val url = "$base/realtime/v1/websocket?apikey=${api.config.anonKey}&vsn=1.0.0&access_token=$token"

                http.webSocket(urlString = url) {
                    var ref = 0
                    suspend fun sendPhx(event: String, topic: String, payload: kotlinx.serialization.json.JsonObject) {
                        ref++
                        send(Frame.Text(buildJsonObject {
                            put("topic", topic); put("event", event); put("payload", payload); put("ref", ref.toString())
                        }.toString()))
                    }
                    tables.forEach { table ->
                        val topic = "realtime:public:$table"
                        sendPhx("phx_join", topic, buildJsonObject {
                            put("config", buildJsonObject {
                                put("broadcast", buildJsonObject { put("self", false) })
                                put("presence", buildJsonObject { put("key", "") })
                                put("postgres_changes", kotlinx.serialization.json.buildJsonArray {
                                    add(buildJsonObject { put("event", "*"); put("schema", "public"); put("table", table) })
                                })
                                put("access_token", token)
                            })
                        })
                    }
                    // heartbeat
                    launch {
                        while (isActive) {
                            delay(30_000)
                            sendPhx("heartbeat", "phoenix", JsonObjectEmpty)
                        }
                    }
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            val text = frame.readText()
                            if (text.contains("postgres_changes")) sync.requestImmediate()
                        }
                    }
                }
            } catch (_: Exception) {
                // reconnect
            }
            if (scope.isActive) delay(5_000)
        }
    }

    private companion object {
        val JsonObjectEmpty = kotlinx.serialization.json.JsonObject(emptyMap())
    }
}
