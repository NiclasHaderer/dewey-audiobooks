package io.dewey.server.config

import com.cronutils.model.Cron
import com.sksamuel.hoplite.ConfigFailure
import com.sksamuel.hoplite.ConfigResult
import com.sksamuel.hoplite.DecoderContext
import com.sksamuel.hoplite.Node
import com.sksamuel.hoplite.StringNode
import com.sksamuel.hoplite.decoder.NullHandlingDecoder
import com.sksamuel.hoplite.fp.invalid
import com.sksamuel.hoplite.fp.valid
import io.dewey.server.common.extensions.nextExecution
import io.dewey.server.common.extensions.toCron
import kotlin.reflect.KType

class CronDecoder : NullHandlingDecoder<Cron> {
    override fun supports(type: KType): Boolean = type.classifier == Cron::class

    override fun safeDecode(
        node: Node,
        type: KType,
        context: DecoderContext,
    ): ConfigResult<Cron> =
        if (node is StringNode) {
            // One that parses but can never fire, such as "0 0 30 2 *", is as wrong as one that does not parse
            runCatching {
                node.value
                    .toCron()
                    .also { it.nextExecution() }
                    .valid()
            }.getOrElse { ConfigFailure.DecodeError(node, type).invalid() }
        } else {
            ConfigFailure.DecodeError(node, type).invalid()
        }
}
