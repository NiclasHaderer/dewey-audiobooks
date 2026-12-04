package io.dewey.server.config

import com.cronutils.model.Cron
import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.addMapSource
import kotlin.test.Test
import kotlin.test.assertTrue

data class Schedule(
    val cron: Cron,
)

class CronDecoderTest {
    private fun load(cron: String) =
        ConfigLoaderBuilder
            .default()
            .addDecoder(CronDecoder())
            .addMapSource(mapOf("cron" to cron))
            .build()
            .loadConfig<Schedule>()

    @Test
    fun `a cron that fires is accepted`() {
        assertTrue(load("0 2 * * *").isValid())
    }

    @Test
    fun `a cron that parses but can never fire is rejected`() {
        assertTrue(load("0 0 30 2 *").isInvalid())
    }
}
