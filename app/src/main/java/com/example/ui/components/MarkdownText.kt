package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoTextStyle

sealed class MarkdownBlock {
  data class Heading(val level: Int, val text: String) : MarkdownBlock()
  data class Paragraph(val text: String) : MarkdownBlock()
  data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock()
  data class NumberedItem(val indentLevel: Int, val number: String, val text: String) : MarkdownBlock()
  data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
  data class Blockquote(val text: String) : MarkdownBlock()
  data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock()
  data object HorizontalRule : MarkdownBlock()
}

@Composable
fun MarkdownText(
  markdown: String,
  modifier: Modifier = Modifier,
  baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
  textColor: Color = LocalContentColor.current,
) {
  val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
  val codeBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
  val codeBorder = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
  val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
  val primaryColor = MaterialTheme.colorScheme.primary
  val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    blocks.forEach { block ->
      when (block) {
        is MarkdownBlock.Heading -> {
          val headingStyle =
            when (block.level) {
              1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
              2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
              3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
              else -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            }
          Text(
            text =
              parseInlineMarkdown(
                text = block.text,
                inlineCodeBg = inlineCodeBg,
                inlineCodeColor = primaryColor,
                linkColor = primaryColor,
              ),
            style = headingStyle,
            color = textColor,
            modifier = Modifier.padding(top = 2.dp),
          )
        }

        is MarkdownBlock.Paragraph -> {
          Text(
            text =
              parseInlineMarkdown(
                text = block.text,
                inlineCodeBg = inlineCodeBg,
                inlineCodeColor = primaryColor,
                linkColor = primaryColor,
              ),
            style = baseStyle,
            color = textColor,
          )
        }

        is MarkdownBlock.BulletItem -> {
          val startPad = (block.indentLevel.coerceAtMost(3) * 14).dp
          val bulletChar = if (block.indentLevel > 0) "◦" else "•"
          Row(
            modifier = Modifier.fillMaxWidth().padding(start = startPad),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              text = bulletChar,
              style = baseStyle.copy(fontWeight = FontWeight.Bold),
              color = primaryColor,
              modifier = Modifier.width(18.dp),
            )
            Text(
              text =
                parseInlineMarkdown(
                  text = block.text,
                  inlineCodeBg = inlineCodeBg,
                  inlineCodeColor = primaryColor,
                  linkColor = primaryColor,
                ),
              style = baseStyle,
              color = textColor,
              modifier = Modifier.weight(1f),
            )
          }
        }

        is MarkdownBlock.NumberedItem -> {
          val startPad = (block.indentLevel.coerceAtMost(3) * 14).dp
          Row(
            modifier = Modifier.fillMaxWidth().padding(start = startPad),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              text = "${block.number}.",
              style = baseStyle.copy(fontWeight = FontWeight.SemiBold),
              color = primaryColor,
              modifier = Modifier.padding(end = 6.dp),
            )
            Text(
              text =
                parseInlineMarkdown(
                  text = block.text,
                  inlineCodeBg = inlineCodeBg,
                  inlineCodeColor = primaryColor,
                  linkColor = primaryColor,
                ),
              style = baseStyle,
              color = textColor,
              modifier = Modifier.weight(1f),
            )
          }
        }

        is MarkdownBlock.Blockquote -> {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(8.dp))
                .background(codeBg.copy(alpha = 0.55f))
                .padding(end = 10.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .width(4.dp)
                  .fillMaxHeight()
                  .background(primaryColor)
            )
            Text(
              text =
                parseInlineMarkdown(
                  text = block.text,
                  inlineCodeBg = inlineCodeBg,
                  inlineCodeColor = primaryColor,
                  linkColor = primaryColor,
                ),
              style = baseStyle.copy(fontStyle = FontStyle.Italic),
              color = mutedColor,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }

        is MarkdownBlock.CodeBlock -> {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = codeBg,
            modifier =
              Modifier
                .fillMaxWidth()
                .border(1.dp, codeBorder, RoundedCornerShape(10.dp)),
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              if (block.language.isNotBlank()) {
                Text(
                  text = block.language.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = primaryColor,
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .background(inlineCodeBg.copy(alpha = 0.5f))
                      .padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
              Text(
                text = block.code,
                style = MonoTextStyle,
                color = textColor,
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
              )
            }
          }
        }

        is MarkdownBlock.TableBlock -> {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = codeBg,
            modifier =
              Modifier
                .fillMaxWidth()
                .border(1.dp, codeBorder, RoundedCornerShape(10.dp)),
          ) {
            Column(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState())
                  .padding(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                modifier =
                  Modifier
                    .background(inlineCodeBg.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                block.headers.forEach { header ->
                  Text(
                    text =
                      parseInlineMarkdown(
                        text = header,
                        inlineCodeBg = inlineCodeBg,
                        inlineCodeColor = primaryColor,
                        linkColor = primaryColor,
                      ),
                    style = MaterialTheme.typography.labelLarge,
                    color = primaryColor,
                    modifier = Modifier.width(120.dp),
                  )
                }
              }
              HorizontalDivider(color = codeBorder)
              block.rows.forEach { rowCells ->
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  block.headers.indices.forEach { idx ->
                    val cell = rowCells.getOrElse(idx) { "" }
                    Text(
                      text =
                        parseInlineMarkdown(
                          text = cell,
                          inlineCodeBg = inlineCodeBg,
                          inlineCodeColor = primaryColor,
                          linkColor = primaryColor,
                        ),
                      style = MaterialTheme.typography.bodyMedium,
                      color = textColor,
                      modifier = Modifier.width(120.dp),
                    )
                  }
                }
              }
            }
          }
        }

        MarkdownBlock.HorizontalRule -> {
          HorizontalDivider(
            color = codeBorder,
            modifier = Modifier.padding(vertical = 2.dp),
          )
        }
      }
    }
  }
}

internal fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
  val lines = input.replace("\r\n", "\n").split("\n")
  val blocks = mutableListOf<MarkdownBlock>()
  val paragraphBuffer = mutableListOf<String>()

  fun flushParagraph() {
    if (paragraphBuffer.isNotEmpty()) {
      blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.joinToString("\n")))
      paragraphBuffer.clear()
    }
  }

  val headingRegex = Regex("^(#{1,4})\\s+(.+)$")
  val bulletRegex = Regex("^(\\s*)[-*•]\\s+(.+)$")
  val numberedRegex = Regex("^(\\s*)(\\d+)[.)]\\s+(.+)$")
  val hrRegex = Regex("^\\s*(?:[-*_]\\s*){3,}$")
  val tableSepRegex = Regex("^\\|?(?:\\s*:?-{2,}:?\\s*\\|)+\\s*:?-{2,}:?\\s*\\|?$")

  var i = 0
  while (i < lines.size) {
    val line = lines[i]
    val trimmed = line.trim()

    // Fenced code block (supports unclosed blocks while streaming)
    if (trimmed.startsWith("```")) {
      flushParagraph()
      val lang = trimmed.removePrefix("```").trim()
      val codeLines = mutableListOf<String>()
      i++
      while (i < lines.size && !lines[i].trim().startsWith("```")) {
        codeLines.add(lines[i])
        i++
      }
      if (i < lines.size && lines[i].trim().startsWith("```")) {
        i++
      }
      blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
      continue
    }

    if (trimmed.isEmpty()) {
      flushParagraph()
      i++
      continue
    }

    if (hrRegex.matches(trimmed)) {
      flushParagraph()
      blocks.add(MarkdownBlock.HorizontalRule)
      i++
      continue
    }

    // Markdown table detection: header line with pipes followed by separator line
    if (trimmed.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
      flushParagraph()
      val headers = parseTableRow(trimmed)
      i += 2
      val rows = mutableListOf<List<String>>()
      while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
        rows.add(parseTableRow(lines[i].trim()))
        i++
      }
      blocks.add(MarkdownBlock.TableBlock(headers, rows))
      continue
    }

    val headingMatch = headingRegex.find(trimmed)
    if (headingMatch != null) {
      flushParagraph()
      blocks.add(
        MarkdownBlock.Heading(
          level = headingMatch.groupValues[1].length,
          text = headingMatch.groupValues[2].trim(),
        )
      )
      i++
      continue
    }

    if (trimmed.startsWith(">")) {
      flushParagraph()
      val quoteLines = mutableListOf<String>()
      while (i < lines.size && lines[i].trim().startsWith(">")) {
        quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
        i++
      }
      blocks.add(MarkdownBlock.Blockquote(quoteLines.joinToString("\n")))
      continue
    }

    val bulletMatch = bulletRegex.find(line)
    if (bulletMatch != null) {
      flushParagraph()
      val indentSpaces = bulletMatch.groupValues[1].length
      blocks.add(
        MarkdownBlock.BulletItem(
          indentLevel = indentSpaces / 2,
          text = bulletMatch.groupValues[2].trim(),
        )
      )
      i++
      continue
    }

    val numMatch = numberedRegex.find(line)
    if (numMatch != null) {
      flushParagraph()
      val indentSpaces = numMatch.groupValues[1].length
      blocks.add(
        MarkdownBlock.NumberedItem(
          indentLevel = indentSpaces / 2,
          number = numMatch.groupValues[2],
          text = numMatch.groupValues[3].trim(),
        )
      )
      i++
      continue
    }

    paragraphBuffer.add(line.trimEnd())
    i++
  }

  flushParagraph()
  return blocks
}

private fun parseTableRow(row: String): List<String> {
  return row
    .trim()
    .removePrefix("|")
    .removeSuffix("|")
    .split("|")
    .map { it.trim() }
}

internal fun parseInlineMarkdown(
  text: String,
  inlineCodeBg: Color = Color(0x33808080),
  inlineCodeColor: Color = Color(0xFF38BDF8),
  linkColor: Color = Color(0xFF38BDF8),
): AnnotatedString {
  return buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
      // Inline code: `...`
      if (text[i] == '`') {
        val end = text.indexOf('`', i + 1)
        if (end > i + 1) {
          val code = text.substring(i + 1, end)
          val startIdx = length
          append(" $code ")
          addStyle(
            style =
              SpanStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 13.sp,
                background = inlineCodeBg,
                color = inlineCodeColor,
              ),
            start = startIdx,
            end = length,
          )
          i = end + 1
          continue
        }
      }

      // Markdown Link: [label](url)
      if (text[i] == '[') {
        val closeBracket = text.indexOf(']', i + 1)
        if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
          val closeParen = text.indexOf(')', closeBracket + 2)
          if (closeParen > closeBracket + 2) {
            val label = text.substring(i + 1, closeBracket)
            val url = text.substring(closeBracket + 2, closeParen).trim()
            if (url.startsWith("http://") || url.startsWith("https://")) {
              val startIdx = length
              append(label)
              addLink(
                url =
                  LinkAnnotation.Url(
                    url = url,
                    styles =
                      TextLinkStyles(
                        style =
                          SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.Medium,
                          )
                      ),
                  ),
                start = startIdx,
                end = length,
              )
              i = closeParen + 1
              continue
            }
          }
        }
      }

      // Bold + Italic: ***...*** or ___...___
      if (i + 2 < n &&
        ((text[i] == '*' && text[i + 1] == '*' && text[i + 2] == '*') ||
          (text[i] == '_' && text[i + 1] == '_' && text[i + 2] == '_'))
      ) {
        val delim = text.substring(i, i + 3)
        val end = text.indexOf(delim, i + 3)
        if (end > i + 3) {
          val inner = parseInlineMarkdown(text.substring(i + 3, end), inlineCodeBg, inlineCodeColor, linkColor)
          val startIdx = length
          append(inner)
          addStyle(
            SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
            start = startIdx,
            end = length,
          )
          i = end + 3
          continue
        }
      }

      // Bold: **...** or __...__
      if (i + 1 < n &&
        ((text[i] == '*' && text[i + 1] == '*') || (text[i] == '_' && text[i + 1] == '_'))
      ) {
        val delim = text.substring(i, i + 2)
        val end = text.indexOf(delim, i + 2)
        if (end > i + 2) {
          val inner = parseInlineMarkdown(text.substring(i + 2, end), inlineCodeBg, inlineCodeColor, linkColor)
          val startIdx = length
          append(inner)
          addStyle(SpanStyle(fontWeight = FontWeight.Bold), start = startIdx, end = length)
          i = end + 2
          continue
        }
      }

      // Strikethrough: ~~...~~
      if (i + 1 < n && text[i] == '~' && text[i + 1] == '~') {
        val end = text.indexOf("~~", i + 2)
        if (end > i + 2) {
          val inner = parseInlineMarkdown(text.substring(i + 2, end), inlineCodeBg, inlineCodeColor, linkColor)
          val startIdx = length
          append(inner)
          addStyle(
            SpanStyle(textDecoration = TextDecoration.LineThrough),
            start = startIdx,
            end = length,
          )
          i = end + 2
          continue
        }
      }

      // Italic: *...* or boundary _..._ (avoid splitting snake_case identifiers like ep_weather)
      if (text[i] == '*' || text[i] == '_') {
        val marker = text[i]
        val prevIsWord = i > 0 && text[i - 1].isLetterOrDigit()
        if (marker == '*' || !prevIsWord) {
          val end = text.indexOf(marker, i + 1)
          val validClose =
            end > i + 1 &&
              text[i + 1] != ' ' &&
              text[end - 1] != ' ' &&
              (marker == '*' || end + 1 >= n || !text[end + 1].isLetterOrDigit())
          if (validClose) {
            val inner =
              parseInlineMarkdown(text.substring(i + 1, end), inlineCodeBg, inlineCodeColor, linkColor)
            val startIdx = length
            append(inner)
            addStyle(SpanStyle(fontStyle = FontStyle.Italic), start = startIdx, end = length)
            i = end + 1
            continue
          }
        }
      }

      append(text[i])
      i++
    }
  }
}
