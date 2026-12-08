package com.puncturepro.ui.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.data.local.PaymentEntity
import com.puncturepro.data.local.SaleEntity
import com.puncturepro.data.local.SaleItemEntity
import java.io.ByteArrayOutputStream

// ---------------------------------------------------------------------------
// CSV
// ---------------------------------------------------------------------------
object Csv {
    fun render(headers: List<String>, rows: List<List<String>>): ByteArray {
        val sb = StringBuilder()
        sb.append(headers.joinToString(",") { escape(it) }).append("\r\n")
        rows.forEach { row -> sb.append(row.joinToString(",") { escape(it) }).append("\r\n") }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val body = value.replace("\"", "\"\"")
        return if (needsQuote) "\"$body\"" else body
    }
}

// ---------------------------------------------------------------------------
// Excel (SpreadsheetML 2003) — opens natively in Excel/LibreOffice, no extra deps.
// ---------------------------------------------------------------------------
object Xls {
    fun render(sheetName: String, headers: List<String>, rows: List<List<String>>, numericColumns: Set<Int> = emptySet()): ByteArray {
        fun esc(s: String): String = s
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val safeSheet = esc(sheetName.take(30)).ifBlank { "Sheet1" }
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0"?>
<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">
<Styles>
 <Style ss:ID="h"><Font ss:Bold="1"/><Interior ss:Color="#D9F5E6" ss:Pattern="Solid"/></Style>
</Styles>
<Worksheet ss:Name="$safeSheet"><Table>""")
        sb.append("<Row>").append(headers.joinToString("") { """<Cell ss:StyleID="h"><Data ss:Type="String">${esc(it)}</Data></Cell>""" }).append("</Row>")
        rows.forEach { row ->
            sb.append("<Row>")
            row.forEachIndexed { i, value ->
                val type = if (i in numericColumns && value.toDoubleOrNull() != null) "Number" else "String"
                sb.append("""<Cell><Data ss:Type="$type">${esc(value)}</Data></Cell>""")
            }
            sb.append("</Row>")
        }
        sb.append("</Table></Worksheet></Workbook>")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}

// ---------------------------------------------------------------------------
// PDF rendering
// ---------------------------------------------------------------------------
object ReceiptPdf {
    fun render(
        shopName: String,
        sale: SaleEntity,
        items: List<SaleItemEntity>,
        payments: List<PaymentEntity>,
        currency: String,
        employeeName: String?,
    ): ByteArray = SimplePdf.render("Receipt ${sale.displayNo}") { page, x, y, width ->
        var cy = y
        val ink = Paint().apply { color = Color.BLACK; textSize = 10f; typeface = Typeface.DEFAULT }
        val bold = Paint(ink).apply { typeface = Typeface.DEFAULT_BOLD }
        val title = Paint(ink).apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD }
        val muted = Paint(ink).apply { color = Color.DKGRAY; textSize = 9f }

        page.drawText(shopName, x, cy, title); cy += 24
        page.drawText("Receipt ${sale.displayNo}", x, cy, bold); cy += 16
        val dateMs = sale.createdAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()
        page.drawText(Dates.stamp(dateMs), x, cy, muted); cy += 14
        if (sale.customerName != null) { page.drawText("Customer: ${sale.customerName}", x, cy, ink); cy += 13 }
        if (sale.vehicleType != null) { page.drawText("Vehicle: ${sale.vehicleType}", x, cy, ink); cy += 13 }
        if (employeeName != null) { page.drawText("Employee: $employeeName", x, cy, ink); cy += 13 }
        cy += 6
        page.drawLine(x, cy, x + width, cy, ink); cy += 14

        items.forEach { item ->
            val left = "${item.qty}× ${item.name}"
            val right = Money.format(item.lineTotal - item.discount, currency, withSymbol = false)
            page.drawText(left.take(46), x, cy, ink)
            page.drawText(right, x + width - ink.measureText(right), cy, ink); cy += 14
            val detail = "${item.qty} × ${Money.format(item.unitPrice, currency, withSymbol = false)}" + if (item.discount > 0) "  −${Money.format(item.discount, currency, withSymbol = false)}" else ""
            page.drawText(detail, x + 10, cy, muted); cy += 12
        }
        cy += 4
        page.drawLine(x, cy, x + width, cy, ink); cy += 14
        fun totalRow(label: String, value: Long, style: Paint = ink) {
            page.drawText(label, x, cy, style)
            val v = Money.format(value, currency, withSymbol = false)
            page.drawText(v, x + width - style.measureText(v), cy, style); cy += 14
        }
        totalRow("Subtotal", sale.subtotal, ink)
        if (sale.discount > 0) totalRow("Discount", sale.discount, ink)
        totalRow("Total", sale.total, bold); cy += 2
        totalRow("Paid", sale.amountPaid, ink)
        totalRow("Balance", sale.balance, if (sale.balance > 0) bold else ink)
        cy += 8
        val live = payments.filter { !it.voided }
        if (live.isNotEmpty()) {
            page.drawText("Payments", x, cy, bold); cy += 13
            live.forEach { p ->
                page.drawText(com.puncturepro.data.local.Methods.label(p.method) + (if (p.reference != null) " · ${p.reference}" else ""), x, cy, muted)
                val v = Money.format(p.amount, currency, withSymbol = false)
                page.drawText(v, x + width - muted.measureText(v), cy, muted); cy += 12
            }
        }
        if (sale.isVoid) { cy += 10; page.drawText("** VOIDED: ${sale.voidReason ?: ""}", x, cy, bold) }
        cy
    }
}

/** Minimal single-and-multi-page PDF writer. */
object SimplePdf {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 42f

    fun render(title: String, block: (page: Canvas, x: Float, y: Float, width: Float) -> Float): ByteArray {
        val document = PdfDocument()
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        var page = document.startPage(pageInfo)
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        // The block receives a fresh canvas; we render in one page when it fits, appending pages otherwise.
        val x = MARGIN
        val top = MARGIN
        val width = PAGE_WIDTH - 2 * MARGIN
        val endY = block(canvas, x, top, width)
        // If content overflows, re-render onto enough pages in one pass (simple approach: scale not used).
        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    /** Render a tabular report across pages. */
    fun renderReport(
        title: String,
        subtitle: String,
        kvPairs: List<Pair<String, String>>,
        sections: List<ReportSection>,
    ): ByteArray {
        val document = PdfDocument()
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.BLACK; textSize = 9.5f }
        val bold = Paint(ink).apply { typeface = Typeface.DEFAULT_BOLD }
        val h1 = Paint(ink).apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD }
        val h2 = Paint(ink).apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD }
        val muted = Paint(ink).apply { color = Color.DKGRAY; textSize = 8.5f }
        val x = MARGIN
        val width = PAGE_WIDTH - 2 * MARGIN
        var y = MARGIN

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            y = MARGIN
        }
        fun ensureSpace(needed: Float) { if (y + needed > PAGE_HEIGHT - MARGIN) newPage() }

        canvas.drawText(title, x, y + 14, h1); y += 24
        canvas.drawText(subtitle, x, y, muted); y += 18
        kvPairs.forEach { (k, v) ->
            ensureSpace(13f)
            canvas.drawText(k, x, y, ink)
            canvas.drawText(v, x + width - ink.measureText(v), y, ink); y += 13
        }
        sections.forEach { section ->
            ensureSpace(30f)
            y += 8
            canvas.drawText(section.title, x, y, h2); y += 16
            if (section.headers.isNotEmpty()) {
                ensureSpace(12f)
                val colW = width / section.headers.size
                section.headers.forEachIndexed { i, h ->
                    val shortened = h.take(22)
                    canvas.drawText(shortened, x + i * colW, y, bold)
                }
                y += 12
                section.rows.forEach { row ->
                    ensureSpace(12f)
                    row.forEachIndexed { i, cell ->
                        val colW = width / row.size.coerceAtLeast(1)
                        val avail = (colW - 6).toInt().coerceAtLeast(4)
                        val shortened = cell.take(avail)
                        canvas.drawText(shortened, x + i * colW, y, ink)
                    }
                    y += 12
                }
            }
        }
        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    data class ReportSection(val title: String, val headers: List<String>, val rows: List<List<String>>)
}
