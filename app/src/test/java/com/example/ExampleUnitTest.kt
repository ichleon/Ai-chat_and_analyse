package com.example

import com.example.data.ai.AiOrchestrator
import com.example.data.cron.CronSchedulerManager
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseInlineMarkdown
import com.example.ui.components.parseMarkdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

  @Test
  fun pureJsonDetection_and_streamingSanitization_work() {
    val hallucinatedToolJson =
      """{"name":"call_api_endpoint","arguments":{"endpoint_name":"http://api.example.com/sensor/data"}}"""
    assertTrue(AiOrchestrator.isPureJsonResponse(hallucinatedToolJson))
    assertEquals("", AiOrchestrator.sanitizeStreamingPreview(hallucinatedToolJson))

    val fencedJson =
      """
      ```json
      {"status": "ok", "count": 3}
      ```
      """.trimIndent()
    assertTrue(AiOrchestrator.isPureJsonResponse(fencedJson))
    assertEquals("", AiOrchestrator.sanitizeStreamingPreview(fencedJson))

    val naturalGerman = "Hallo! Wie kann ich dir heute bei deinen SQL-Tabellen oder APIs helfen?"
    assertFalse(AiOrchestrator.isPureJsonResponse(naturalGerman))
    assertEquals(naturalGerman, AiOrchestrator.sanitizeStreamingPreview(naturalGerman))
  }

  @Test
  fun markdownParsing_handlesHeadingsListsBoldAndSnakeCase() {
    val sample =
      """
      ## Übersicht
      - **Wichtig**: Tabelle `ep_weather_data` prüfen
      1. Erster Schritt
      ```sql
      SELECT * FROM ep_weather_data;
      ```
      """.trimIndent()

    val blocks = parseMarkdownBlocks(sample)
    assertTrue(blocks[0] is MarkdownBlock.Heading)
    assertTrue(blocks[1] is MarkdownBlock.BulletItem)
    assertTrue(blocks[2] is MarkdownBlock.NumberedItem)
    assertTrue(blocks[3] is MarkdownBlock.CodeBlock)

    val inline = parseInlineMarkdown("**Fett** und *kursiv* sowie ep_weather_data")
    assertEquals("Fett und kursiv sowie ep_weather_data", inline.text)
    assertTrue(inline.spanStyles.size >= 2)
  }
}
