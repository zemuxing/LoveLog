package com.lovelog.app.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

private const val INK = 0xFF2B1821.toInt()
private const val BODY = 0xFF3D2D34.toInt()
private const val MUTED = 0xFF7B6A72.toInt()
private const val ACCENT = 0xFFC2185B.toInt()
private const val LINE = 0xFFECE0E5.toInt()
private const val SOFT = 0xFFFBF1F5.toInt()

private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 100): List<String> {
    val result = mutableListOf<String>()
    text.split('\n').forEach { paragraph ->
        if (paragraph.isEmpty()) {
            result += ""
            return@forEach
        }
        var index = 0
        while (index < paragraph.length) {
            val count = paint.breakText(paragraph, index, paragraph.length, true, maxWidth, null).coerceAtLeast(1)
            result += paragraph.substring(index, index + count)
            index += count
        }
    }
    if (result.isEmpty()) result += ""
    return if (result.size > maxLines) result.take(maxLines).toMutableList().also {
        val last = it.last()
        it[it.lastIndex] = if (last.length > 1) last.dropLast(1) + "…" else "…"
    } else result
}

private fun PdfPaint(size: Float, color: Int, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size
    this.color = color
    typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

/** A4 (595 x 842 pt) vector-ish PDF report with repeated table headers and page numbers. */
private class PdfReportLayout(private val document: PdfDocument, private val data: ReportData) {
    private val pageWidth = 595f
    private val pageHeight = 842f
    private val margin = 36f
    private val contentWidth = pageWidth - margin * 2
    private val bottomLimit = pageHeight - 46f
    private val title = PdfPaint(21f, INK, true)
    private val brand = PdfPaint(10f, ACCENT, true)
    private val subtitle = PdfPaint(9f, MUTED)
    private val section = PdfPaint(13f, INK, true)
    private val body = PdfPaint(9f, BODY)
    private val bodyBold = PdfPaint(9f, INK, true)
    private val small = PdfPaint(8f, MUTED)
    private val footer = PdfPaint(7.5f, MUTED)
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SOFT }

    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var y = 0f
    private var pageNumber = 0
    private var firstPage = true

    fun build() {
        startPage()
        drawHeader()
        drawSectionTitle("概览")
        drawOverview()
        if (data.periodSummary.isNotEmpty()) {
            drawSectionTitle("经期摘要")
            drawKeyValues(data.periodSummary)
            drawSectionTitle("经期记录明细")
            drawTable(data.periodHeaders, data.periodRows, floatArrayOf(2.3f, 1f, 1f), data.periodTableNote)
        }
        if (data.sexSummary.isNotEmpty()) {
            drawSectionTitle("亲密摘要")
            drawKeyValues(data.sexSummary)
            drawSectionTitle("亲密记录明细")
            drawTable(data.sexHeaders, data.sexRows, floatArrayOf(2.4f, 1.4f, 0.7f), data.sexTableNote)
        }
        drawSectionTitle("说明")
        drawNotes()
        finishPage()
    }

    private fun startPage() {
        pageNumber++
        val newPage = document.startPage(PdfDocument.PageInfo.Builder(pageWidth.toInt(), pageHeight.toInt(), pageNumber).create())
        page = newPage
        canvas = newPage.canvas
        firstPage = pageNumber == 1
        // Footer is painted first so content can never cover it.
        newPage.canvas.drawText("LoveLog · 本机生成 · 仅供个人记录参考", margin, pageHeight - 22f, footer)
        val numberText = "第 $pageNumber 页"
        newPage.canvas.drawText(numberText, pageWidth - margin - footer.measureText(numberText), pageHeight - 22f, footer)
        y = if (firstPage) 56f else 50f
        if (!firstPage) {
            newPage.canvas.drawText("LoveLog 报告（续）", margin, y, brand)
            y += 16f
        }
    }

    private fun finishPage() {
        page?.let { document.finishPage(it) }
        page = null
        canvas = null
    }

    private fun newPage() {
        finishPage()
        startPage()
    }

    private fun ensure(height: Float) {
        if (y + height > bottomLimit) newPage()
    }

    private fun drawHeader() {
        val c = canvas ?: return
        c.drawText("LOVELOG", margin, y, brand)
        y += 28f
        c.drawText(data.title, margin, y, title)
        y += 18f
        c.drawText("内容：${data.contentLabel}    生成时间：${data.generatedAtText}", margin, y, subtitle)
        y += 13f
        val rangeLines = wrapText("统计范围：${data.rangeText}", subtitle, contentWidth)
        rangeLines.forEach { line ->
            c.drawText(line, margin, y, subtitle)
            y += 12f
        }
        y += 4f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LINE; strokeWidth = 0.8f }
        c.drawLine(margin, y, pageWidth - margin, y, line)
        y += 16f
    }

    private fun drawSectionTitle(text: String) {
        ensure(36f)
        val c = canvas ?: return
        y += 6f
        c.drawRoundRect(RectF(margin, y - 10f, margin + 3f, y + 3f), 1.5f, 1.5f, accentPaint)
        c.drawText(text, margin + 9f, y, section)
        y += 16f
    }

    private fun drawOverview() {
        val items = data.overview
        if (items.isEmpty()) return
        val columns = 2
        val rows = (items.size + columns - 1) / columns
        val cellGap = 8f
        val cellHeight = 36f
        ensure(rows * (cellHeight + cellGap) + 4f)
        val c = canvas ?: return
        val cellWidth = (contentWidth - cellGap) / columns
        items.forEachIndexed { index, pair ->
            val row = index / columns
            val col = index % columns
            val left = margin + col * (cellWidth + cellGap)
            val top = y + row * (cellHeight + cellGap)
            c.drawRoundRect(RectF(left, top, left + cellWidth, top + cellHeight), 6f, 6f, fillPaint)
            c.drawText(pair.first, left + 10f, top + 13f, small)
            c.drawText(pair.second, left + 10f, top + 28f, PdfPaint(12f, INK, true))
        }
        y += rows * (cellHeight + cellGap) + 4f
    }

    private fun drawKeyValues(items: List<Pair<String, String>>) {
        ensure(items.size * 16f + 4f)
        val c = canvas ?: return
        items.forEach { pair ->
            c.drawText(pair.first, margin + 2f, y + 9f, body)
            c.drawText(pair.second, margin + 200f, y + 9f, bodyBold)
            y += 16f
        }
        y += 4f
    }

    private fun drawTable(headers: List<String>, rows: List<List<String>>, weights: FloatArray, emptyNote: String) {
        val totalWeight = weights.sum()
        val columnWidths = FloatArray(weights.size) { weights[it] / totalWeight * contentWidth }
        val rowPaddingV = 4.5f
        val lineHeight = 11.5f
        val cellPadH = 5f

        fun measureRow(cells: List<String>, paint: Paint): List<List<String>> =
            cells.mapIndexed { index, text -> wrapText(text, paint, columnWidths[index] - cellPadH * 2, 5) }

        fun drawHeaderRow() {
            val c = canvas ?: return
            val wrapped = measureRow(headers, bodyBold)
            val rowHeight = wrapped.maxOf { it.size } * lineHeight + rowPaddingV * 2
            c.drawRect(margin, y, margin + contentWidth, y + rowHeight, fillPaint)
            var x = margin
            wrapped.forEachIndexed { index, lines ->
                lines.forEachIndexed { lineIndex, line ->
                    c.drawText(line, x + cellPadH, y + rowPaddingV + 9f + lineIndex * lineHeight, bodyBold)
                }
                x += columnWidths[index]
            }
            y += rowHeight
        }

        if (rows.isEmpty()) {
            ensure(36f)
            val c = canvas ?: return
            c.drawText(emptyNote, margin + 2f, y + 14f, small)
            y += 24f
            return
        }

        val firstWrapped = measureRow(rows.first(), body)
        val firstHeight = firstWrapped.maxOf { it.size } * lineHeight + rowPaddingV * 2
        ensure(firstHeight + lineHeight + rowPaddingV * 2 + 4f)
        drawHeaderRow()

        rows.forEachIndexed { rowIndex, cells ->
            var wrapped = measureRow(cells, body)
            var rowHeight = wrapped.maxOf { it.size } * lineHeight + rowPaddingV * 2
            if (y + rowHeight > bottomLimit) {
                newPage()
                drawHeaderRow()
                wrapped = measureRow(cells, body)
                rowHeight = wrapped.maxOf { it.size } * lineHeight + rowPaddingV * 2
            }
            val c = canvas ?: return
            if (rowIndex % 2 == 1) c.drawRect(margin, y, margin + contentWidth, y + rowHeight, PdfPaint(1f, 0xFFFDF9FB.toInt()).apply { color = 0xFFFDF9FB.toInt() })
            var x = margin
            wrapped.forEachIndexed { index, lines ->
                lines.forEachIndexed { lineIndex, line ->
                    c.drawText(line, x + cellPadH, y + rowPaddingV + 9f + lineIndex * lineHeight, body)
                }
                x += columnWidths[index]
            }
            y += rowHeight
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LINE; strokeWidth = 0.5f }
            c.drawLine(margin, y, margin + contentWidth, y, linePaint)
        }
        y += 6f
    }

    private fun drawNotes() {
        val c = canvas ?: return
        data.notes.forEach { note ->
            val lines = wrapText(note, small, contentWidth - 12f)
            ensure(lines.size * 12f + 5f)
            val cc = canvas ?: return
            lines.forEachIndexed { index, line ->
                if (index == 0) cc.drawText("·", margin + 2f, y + 9f, small)
                cc.drawText(line, margin + 10f, y + 9f, small)
                y += 12f
            }
            y += 4f
        }
    }
}

private class PngReportLayout(private val data: ReportData) {
    private val width = 1080f
    private val padding = 56f
    private val contentWidth = width - padding * 2
    private val maxHeight = 16000f

    private val brand = pngPaint(38f, ACCENT, true)
    private val title = pngPaint(58f, INK, true)
    private val subtitle = pngPaint(27f, MUTED)
    private val section = pngPaint(38f, INK, true)
    private val body = pngPaint(27f, BODY)
    private val bodyBold = pngPaint(27f, INK, true)
    private val small = pngPaint(24f, MUTED)
    private val footer = pngPaint(23f, MUTED)
    private val big = pngPaint(36f, INK, true)
    private val cell = pngPaint(26f, BODY)
    private val cellBold = pngPaint(26f, INK, true)
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SOFT }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LINE; strokeWidth = 2f }

    private fun pngPaint(size: Float, color: Int, bold: Boolean = false): Paint = PdfPaint(size, color, bold)

    private val rangeLines = wrapText("统计范围：${data.rangeText}", subtitle, contentWidth)
    private val tagText = "内容：${data.contentLabel}"
    private val periodRowsWrapped = data.periodRows.map { wrapRow(it, floatArrayOf(2.3f, 1f, 1f)) }
    private val sexRowsWrapped = data.sexRows.map { wrapRow(it, floatArrayOf(2.4f, 1.4f, 0.7f)) }
    private val notesWrapped = data.notes.map { wrapText(it, small, contentWidth - 34f, 8) }

    private fun wrapRow(cells: List<String>, weights: FloatArray, header: Boolean = false): List<List<String>> {
        val totalWeight = weights.sum()
        return cells.mapIndexed { index, text ->
            val colWidth = weights[index] / totalWeight * contentWidth
            wrapText(text, if (header) cellBold else cell, colWidth - 32f, 3)
        }
    }

    private fun tableRowHeight(cells: List<List<String>>): Float = cells.maxOf { it.size } * 36f + 36f

    private fun headerHeight(): Float = tableRowHeight(wrapRow(data.periodHeaders, floatArrayOf(2.3f, 1f, 1f), true))

    private fun headerHeightFor(weights: FloatArray, headers: List<String>): Float = tableRowHeight(wrapRow(headers, weights, true))

    private fun overviewRows(): Int = (data.overview.size + 1) / 2

    private fun overviewHeight(): Float = if (data.overview.isEmpty()) 0f else 58f + overviewRows() * 96f + 28f

    private fun summaryHeight(items: List<Pair<String, String>>): Float = if (items.isEmpty()) 0f else items.size * 58f + 12f

    private fun tableHeight(headers: List<String>, rowsWrapped: List<List<List<String>>>, weights: FloatArray, emptyNote: String): Float {
        val header = headerHeightFor(weights, headers)
        return if (rowsWrapped.isEmpty()) 78f else header + rowsWrapped.sumOf { tableRowHeight(it).toDouble() }.toFloat() + 16f
    }

    private fun notesHeight(): Float {
        var h = 0f
        notesWrapped.forEach { lines -> h += lines.size * 38f + 14f }
        return h
    }

    private fun totalHeight(): Float {
        var h = 24f + 62f + 22f + 72f + 16f + rangeLines.size * 40f + 16f + 62f + 40f + 22f
        h += overviewHeight() + 26f
        if (data.periodSummary.isNotEmpty()) h += 68f + summaryHeight(data.periodSummary) + 22f + 68f + tableHeight(data.periodHeaders, periodRowsWrapped, floatArrayOf(2.3f, 1f, 1f), data.periodTableNote)
        if (data.sexSummary.isNotEmpty()) h += 68f + summaryHeight(data.sexSummary) + 22f + 68f + tableHeight(data.sexHeaders, sexRowsWrapped, floatArrayOf(2.4f, 1.4f, 0.7f), data.sexTableNote)
        h += 68f + notesHeight() + 70f + 70f
        return h
    }

    fun render(bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFFFFF7FA.toInt())
        canvas.drawRect(0f, 0f, width, 14f, accent)
        var y = 24f
        canvas.drawText("LoveLog", padding, y + 38f, brand)
        canvas.drawText("亲密与经期报告", padding, y + 120f, title)
        y += 62f + 22f + 72f + 16f
        val generatedLine = "生成时间：${data.generatedAtText}"
        canvas.drawText(generatedLine, padding, y, subtitle)
        y += 40f
        rangeLines.forEach {
            canvas.drawText(it, padding, y, subtitle)
            y += 40f
        }
        y += 16f
        val tagPaint = pngPaint(27f, Color.WHITE, true)
        val tagWidth = tagPaint.measureText(tagText) + 44f
        canvas.drawRoundRect(RectF(padding, y, padding + tagWidth, y + 48f), 24f, 24f, accent)
        canvas.drawText(tagText, padding + 22f, y + 34f, tagPaint)
        y += 62f

        // Overview card
        if (data.overview.isNotEmpty()) {
            val cardHeight = overviewHeight()
            canvas.drawRoundRect(RectF(padding, y, width - padding, y + cardHeight), 30f, 30f, white)
            canvas.drawText("概览", padding + 30f, y + 48f, section)
            y += 62f
            val gap = 18f
            val cellWidth = (contentWidth - 60f - gap) / 2f
            data.overview.forEachIndexed { index, pair ->
                val row = index / 2
                val col = index % 2
                val left = padding + 30f + col * (cellWidth + gap)
                val top = y + row * 96f
                canvas.drawRoundRect(RectF(left, top, left + cellWidth, top + 80f), 20f, 20f, soft)
                canvas.drawText(pair.first, left + 20f, top + 30f, small)
                canvas.drawText(pair.second, left + 20f, top + 66f, big)
            }
            y += overviewRows() * 96f + 28f + 26f
        }

        if (data.periodSummary.isNotEmpty()) {
            y = drawSection(canvas, "经期摘要", y)
            y = drawSummary(canvas, data.periodSummary, y)
            y += 22f
            y = drawSection(canvas, "经期记录明细（${data.periodRows.size} 条）", y)
            y = drawTable(canvas, data.periodHeaders, periodRowsWrapped, floatArrayOf(2.3f, 1f, 1f), data.periodTableNote, y)
        }
        if (data.sexSummary.isNotEmpty()) {
            y = drawSection(canvas, "亲密摘要", y)
            y = drawSummary(canvas, data.sexSummary, y)
            y += 22f
            y = drawSection(canvas, "亲密记录明细（${data.sexRows.size} 条）", y)
            y = drawTable(canvas, data.sexHeaders, sexRowsWrapped, floatArrayOf(2.4f, 1.4f, 0.7f), data.sexTableNote, y)
        }
        y += 14f
        y = drawSection(canvas, "说明", y)
        notesWrapped.forEach { lines ->
            lines.forEachIndexed { index, lineText ->
                if (index == 0) canvas.drawText("·", padding + 6f, y + 28f, small)
                canvas.drawText(lineText, padding + 28f, y + 28f, small)
                y += 38f
            }
            y += 14f
        }
        y += 28f
        canvas.drawLine(padding, y, width - padding, y, line)
        y += 40f
        canvas.drawText("LoveLog · 本报告在本机生成，数据未上传", padding, y, footer)
    }

    private fun drawSection(canvas: Canvas, text: String, startY: Float): Float {
        var y = startY
        canvas.drawRoundRect(RectF(padding, y - 30f, padding + 8f, y + 4f), 4f, 4f, accent)
        canvas.drawText(text, padding + 22f, y, section)
        y += 38f
        return y
    }

    private fun drawSummary(canvas: Canvas, items: List<Pair<String, String>>, startY: Float): Float {
        var y = startY
        items.forEach { pair ->
            canvas.drawText(pair.first, padding + 8f, y + 34f, body)
            canvas.drawText(pair.second, padding + 520f, y + 34f, bodyBold)
            y += 58f
        }
        return y + 12f
    }

    private fun drawTable(canvas: Canvas, headers: List<String>, rowsWrapped: List<List<List<String>>>, weights: FloatArray, emptyNote: String, startY: Float): Float {
        var y = startY
        if (rowsWrapped.isEmpty()) {
            canvas.drawRoundRect(RectF(padding, y, width - padding, y + 68f), 22f, 22f, white)
            canvas.drawText(emptyNote, padding + 24f, y + 43f, small)
            return y + 78f + 16f
        }
        val totalWeight = weights.sum()
        val colWidths = FloatArray(weights.size) { weights[it] / totalWeight * contentWidth }
        val headerWrapped = wrapRow(headers, weights, true)
        val headerH = tableRowHeight(headerWrapped)
        val radius = 22f
        canvas.drawRoundRect(RectF(padding, y, width - padding, y + headerH), radius, radius, soft)
        drawCells(canvas, headerWrapped, colWidths, y, headerH, cellBold)
        y += headerH
        rowsWrapped.forEachIndexed { rowIndex, cells ->
            val rowH = tableRowHeight(cells)
            if (rowIndex % 2 == 0) {
                canvas.drawRoundRect(RectF(padding, y, width - padding, y + rowH), 0f, 0f, white)
            }
            drawCells(canvas, cells, colWidths, y, rowH, cell)
            y += rowH
            canvas.drawLine(padding + 8f, y, width - padding - 8f, y, line)
        }
        return y + 16f
    }

    private fun drawCells(canvas: Canvas, wrapped: List<List<String>>, colWidths: FloatArray, top: Float, rowHeight: Float, paint: Paint) {
        var x = padding
        wrapped.forEachIndexed { index, lines ->
            val totalTextH = lines.size * 36f
            val startBaseline = top + (rowHeight - totalTextH) / 2f + 28f
            lines.forEachIndexed { lineIndex, text ->
                canvas.drawText(text, x + 16f, startBaseline + lineIndex * 36f, paint)
            }
            x += colWidths[index]
        }
    }

    companion object {
        fun heightFor(data: ReportData): Float {
            val layout = PngReportLayout(data)
            return layout.totalHeight().also {
                if (it > layout.maxHeight) {
                    throw IOException("记录较多，长图将超过尺寸上限（约 16000px）。请缩小日期范围，或选择 PDF 报告。")
                }
            }
        }
    }
}

suspend fun exportReportPdf(context: Context, data: ReportData, uri: Uri) = withContext(Dispatchers.IO) {
    val document = PdfDocument()
    try {
        PdfReportLayout(document, data).build()
        context.contentResolver.openOutputStream(uri, "w")?.use { out ->
            document.writeTo(out)
            out.flush()
        } ?: throw IOException("无法打开导出位置")
    } finally {
        document.close()
    }
}

suspend fun exportReportPng(context: Context, data: ReportData, uri: Uri) = withContext(Dispatchers.IO) {
    val width = 1080
    val height = PngReportLayout.heightFor(data).toInt().coerceAtLeast(800)
    val bitmap = try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    } catch (e: OutOfMemoryError) {
        throw IOException("记录较多，生成图片时内存不足，请缩小日期范围或导出 PDF 报告。")
    }
    try {
        PngReportLayout(data).render(bitmap)
        context.contentResolver.openOutputStream(uri, "w")?.use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("图片编码失败")
            out.flush()
        } ?: throw IOException("无法打开导出位置")
    } finally {
        bitmap.recycle()
    }
}
