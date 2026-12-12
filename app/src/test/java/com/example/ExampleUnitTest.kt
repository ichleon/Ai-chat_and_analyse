package com.example

import com.example.data.cron.CronSchedulerManager
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun cronExpression_and_germanIntervalFormatting_work() {
    assertEquals("*/30 * * * * *", CronSchedulerManager.buildCronExpression(30))
    assertEquals("*/15 * * * *", CronSchedulerManager.buildCronExpression(900))
    assertEquals("0 */2 * * *", CronSchedulerManager.buildCronExpression(7200))

    assertEquals("Alle 30 Sek.", CronSchedulerManager.formatIntervalDe(30))
    assertEquals("Alle 15 Min.", CronSchedulerManager.formatIntervalDe(900))
    assertEquals("Alle 2 Std.", CronSchedulerManager.formatIntervalDe(7200))
  }
}
