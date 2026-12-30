package io.dewey.server.api

import io.dewey.client.models.UpdateJobSchedule
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.login
import io.dewey.server.register
import io.dewey.server.schedules.ScanSchedule
import io.ktor.http.HttpStatusCode
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.toJavaInstant

class JobScheduleTest : DeweyTest() {
    @Test
    fun `libraries are scanned at four at night until an admin changes it`() =
        deweyServer {
            val admin = bearer(login("admin"))

            val initial = api.getJobSchedule(admin).body()
            assertEquals("0 4 * * *", initial.scanCron)
            assertEquals(ZoneId.systemDefault().id, initial.timeZone)
            assertEquals(
                "04:00",
                assertNotNull(initial.nextScanAt)
                    .toJavaInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalTime()
                    .toString(),
            )

            val changed = api.updateJobSchedule(UpdateJobSchedule("30 4 * * 1"), admin).body()
            assertEquals("30 4 * * 1", changed.scanCron)
            assertEquals(changed, api.getJobSchedule(admin).body())
            assertEquals("30 4 * * 1", ScanSchedule().cron, "the next start of the server has to know it too")
        }

    @Test
    fun `the schedule can be turned off`() =
        deweyServer {
            val admin = bearer(login("admin"))

            val off = api.updateJobSchedule(UpdateJobSchedule(null), admin).body()

            assertNull(off.scanCron)
            assertNull(off.nextScanAt)
            assertNull(ScanSchedule().cron)
        }

    @Test
    fun `a cron that is wrong or never runs is refused and changes nothing`() =
        deweyServer {
            val admin = bearer(login("admin"))

            for (cron in listOf("", "at night", "0 25 * * *", "0 0 30 2 *")) {
                assertNull(api.previewJobSchedule(cron, admin).body().nextScanAt, cron)
                assertEquals(
                    HttpStatusCode.BadRequest,
                    api.updateJobSchedule(UpdateJobSchedule(cron), admin).status,
                    cron,
                )
            }
            assertEquals("0 4 * * *", api.getJobSchedule(admin).body().scanCron)
        }

    @Test
    fun `a preview says when a cron runs next without changing the schedule`() =
        deweyServer {
            val admin = bearer(login("admin"))

            assert(assertNotNull(api.previewJobSchedule("*/5 * * * *", admin).body().nextScanAt) > Clock.System.now())
            assertEquals("0 4 * * *", api.getJobSchedule(admin).body().scanCron)
        }

    @Test
    fun `only admins see and change the schedule`() =
        deweyServer {
            register("listener")
            val listener = bearer(login("listener"))

            assertEquals(HttpStatusCode.Forbidden, api.getJobSchedule(listener).status)
            assertEquals(HttpStatusCode.Forbidden, api.previewJobSchedule("0 4 * * *", listener).status)
            assertEquals(HttpStatusCode.Forbidden, api.updateJobSchedule(UpdateJobSchedule(null), listener).status)
        }
}
