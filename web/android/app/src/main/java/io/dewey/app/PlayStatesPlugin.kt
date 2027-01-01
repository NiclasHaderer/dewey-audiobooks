package io.dewey.app

import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.IOException

@CapacitorPlugin(name = "PlayStates")
class PlayStatesPlugin : Plugin() {
    @Serializable
    private class Change(
        val bookId: String,
        val unsynced: PlayStates.Progress?,
    )

    @Serializable
    private class Answer(
        val outcome: PlayStates.Outcome,
    )

    private val scope = CoroutineScope(Dispatchers.IO)

    private val onChange: (String, PlayStates.Progress?) -> Unit = { bookId, unsynced ->
        notifyListeners("change", toPage(Change(bookId, unsynced)))
    }

    override fun load() {
        PlayStates.onChange = onChange
    }

    // When the app is reopened, the new activity can start before the old one is destroyed. Don't remove the new
    // activity's listener then.
    override fun handleOnDestroy() {
        scope.cancel()
        if (PlayStates.onChange === onChange) PlayStates.onChange = null
    }

    @PluginMethod
    fun setPosition(call: PluginCall) {
        val ref = PlayStates.Ref(call.getString("libraryId")!!, call.getString("bookId")!!)
        answer(call, PlayStates.setPosition(context, ref, call.millis("positionMs")!!)) { toPage(Answer(it)) }
    }

    @PluginMethod
    fun flush(call: PluginCall) = answer(call, PlayStates.flush(context, call.getString("bookId")!!)) { JSObject() }

    @PluginMethod
    fun flushAll(call: PluginCall) = answer(call, PlayStates.flushAll(context)) { JSObject().put("sent", it) }

    private fun <T> answer(
        call: PluginCall,
        result: Deferred<T>,
        toPage: (T) -> JSObject,
    ) {
        scope.launch {
            runCatching { result.await() }
                .onSuccess { call.resolve(toPage(it)) }
                .onFailure {
                    val isOffline = it is IOException && it !is ServerApi.Failed
                    call.reject(it.message, if (isOffline) "offline" else null)
                }
        }
    }
}
