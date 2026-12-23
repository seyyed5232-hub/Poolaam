package app.pool.money

import android.content.Context
import android.net.Uri
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.BufferedOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Small streaming OOXML writer: no third-party spreadsheet dependency is needed. */
internal object ExcelExport {
    private data class Sheet(
        val name: String,
        val headers: List<String>,
        val sql: String,
        val dateColumns: Set<Int> = emptySet(),
        val filterColumn: Int? = null,
        val hiddenColumn: Int? = null
    )

    fun write(context: Context, uri: Uri, fromInclusive: Long? = null, toExclusive: Long? = null) {
        val app = context.applicationContext
        ExtraDb.ensure(app)
        TransactionCategoryRepo.ensure(app)
        val db = Db.get(app).readableDatabase
        val sheets = listOf(
            Sheet(
                "حساب‌ها",
                listOf("شناسه", "نام حساب", "فرستنده پیامک", "شناسه کمکی"),
                "SELECT id,name,sender,hint FROM accounts ORDER BY id"
            ),
            Sheet(
                "تراکنش‌ها",
                listOf("شناسه", "حساب", "تاریخ", "نوع", "مبلغ تومان", "مانده", "کارمزد", "وضعیت", "یادداشت", "متن پیامک", "کلید پیامک", "دسته", "زیردسته", "عنوان", "یادداشت تکمیلی"),
                "SELECT t.id,COALESCE(a.name,''),t.ts,t.type,t.amount,t.balance,t.fee,t.status,t.note,t.raw,t.sms_key," +
                    "COALESCE(c.name,''),COALESCE(sc.name,''),COALESCE(m.title,''),COALESCE(m.memo,'') " +
                    "FROM tx t LEFT JOIN accounts a ON a.id=t.account_id " +
                    "LEFT JOIN tx_meta m ON m.tx_id=t.id LEFT JOIN tx_categories c ON c.id=m.category_id " +
                    "LEFT JOIN tx_categories sc ON sc.id=m.subcategory_id ORDER BY t.ts DESC,t.id DESC",
                setOf(2),
                filterColumn = 2
            ),
            Sheet(
                "دسته‌بندی‌ها",
                listOf("شناسه", "نام", "نوع", "دسته والد", "ترتیب", "بایگانی‌شده"),
                "SELECT c.id,c.name,c.kind,COALESCE(p.name,''),c.sort_order,c.archived " +
                    "FROM tx_categories c LEFT JOIN tx_categories p ON p.id=c.parent_id ORDER BY c.kind,c.sort_order,c.id"
            ),
            Sheet(
                "تفکیک تراکنش",
                listOf("شناسه تراکنش", "مبلغ تومان", "دسته", "زیردسته", "توضیحات", "ترتیب"),
                "SELECT s.tx_id,s.amount,c.name,COALESCE(sc.name,''),s.note,s.sort_order,t.ts " +
                    "FROM tx_split_parts s JOIN tx_categories c ON c.id=s.category_id " +
                    "LEFT JOIN tx_categories sc ON sc.id=s.subcategory_id JOIN tx t ON t.id=s.tx_id " +
                    "ORDER BY s.tx_id,s.sort_order,s.id",
                filterColumn = 6,
                hiddenColumn = 6
            ),
            Sheet(
                "اقساط",
                listOf("شناسه", "ارائه‌دهنده", "عنوان", "مبلغ کل", "تعداد پرداخت‌شده", "تعداد کل", "مبلغ هر قسط", "سررسید بعدی", "فاصله روز", "فعال", "حساب پرداخت", "یادآور قبل", "یادآور روز سررسید", "یادآور بعد", "دسته"),
                "SELECT i.id,i.provider,i.title,i.total_amount,i.paid_count,i.total_count,i.installment_amount," +
                    "i.first_due_ts,i.interval_days,i.active,i.payment_account,i.remind_before,i.remind_due,i.remind_after," +
                    "COALESCE(c.name,'') FROM installments i LEFT JOIN installment_categories c ON c.id=i.category_id ORDER BY i.id",
                setOf(7)
            ),
            Sheet(
                "دسته‌های اقساط",
                listOf("شناسه", "نام دسته"),
                "SELECT id,name FROM installment_categories ORDER BY name"
            ),
            Sheet(
                "اشخاص",
                listOf("شناسه", "نام", "مانده قدیمی"),
                "SELECT id,name,amount FROM people ORDER BY name"
            ),
            Sheet(
                "پرداخت اقساط",
                listOf("شناسه", "شناسه قسط", "ارائه‌دهنده", "عنوان", "شماره قسط", "تعداد کل", "مبلغ", "تاریخ پرداخت", "تاریخ قدیمی"),
                "SELECT id,installment_id,provider,title,installment_number,total_count,amount,paid_at,is_legacy " +
                    "FROM installment_payments ORDER BY paid_at,id",
                setOf(7),
                filterColumn = 7
            ),
            Sheet(
                "دفتر اشخاص",
                listOf("شناسه", "شناسه شخص", "نام شخص", "نوع", "مبلغ اولیه", "مانده", "تاریخ ثبت", "سررسید", "یادداشت"),
                "SELECT e.id,e.person_id,p.name,e.direction,e.original_amount,e.remaining_amount,e.created_at,e.due_at,e.note " +
                    "FROM person_entries e LEFT JOIN people p ON p.id=e.person_id ORDER BY e.created_at,e.id",
                setOf(6, 7),
                filterColumn = 6
            ),
            Sheet(
                "تسویه اشخاص",
                listOf("شناسه", "شناسه ثبت", "نام شخص", "نوع", "مبلغ تسویه", "تاریخ تسویه", "مانده پس از تسویه", "یادداشت"),
                "SELECT id,entry_id,person_name,direction,amount,settled_at,remaining_after,note " +
                    "FROM person_settlements ORDER BY settled_at,id",
                setOf(5),
                filterColumn = 5
            )
        )

        val output = app.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("Cannot open Excel destination")
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            writeEntry(zip, "[Content_Types].xml", contentTypes(sheets.size))
            writeEntry(zip, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
            )
            writeEntry(zip, "xl/workbook.xml", workbookXml(sheets))
            writeEntry(zip, "xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            sheets.forEachIndexed { index, sheet ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet${index + 1}.xml"))
                val out = zip
                out.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""".toByteArray(Charsets.UTF_8))
                writeRow(out, 1, sheet.headers.map { it to false })
                db.rawQuery(sheet.sql, null).use { cursor ->
                    var row = 2
                    while (cursor.moveToNext()) {
                        val filterColumn = sheet.filterColumn
                        if (filterColumn != null) {
                            val timestamp = if (cursor.isNull(filterColumn)) null else cursor.getLong(filterColumn)
                            if (timestamp == null || (fromInclusive != null && timestamp < fromInclusive) ||
                                (toExclusive != null && timestamp >= toExclusive)) continue
                        }
                        val values = ArrayList<Pair<String, Boolean>>(cursor.columnCount)
                        for (column in 0 until cursor.columnCount) {
                            if (column == sheet.hiddenColumn) continue
                            val value = if (cursor.isNull(column)) "" else cursor.getString(column).orEmpty()
                            val dateValue = if (column in sheet.dateColumns && value.isNotBlank()) formatDate(value.toLongOrNull()) else value
                            val numeric = column !in sheet.dateColumns &&
                                !cursor.isNull(column) &&
                                cursor.getType(column) in listOf(Cursor.FIELD_TYPE_INTEGER, Cursor.FIELD_TYPE_FLOAT)
                            values.add(dateValue to numeric)
                        }
                        writeRow(out, row++, values)
                    }
                }
                out.write("</sheetData></worksheet>".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    private fun formatDate(timestamp: Long?): String {
        if (timestamp == null || timestamp <= 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }.format(Date(timestamp))
    }

    private fun writeRow(zip: ZipOutputStream, row: Int, values: List<Pair<String, Boolean>>) {
        val xml = StringBuilder("<row r=\"").append(row).append("\">")
        values.forEachIndexed { index, pair ->
            val reference = columnName(index + 1) + row
            val value = escapeXml(pair.first)
            if (pair.second && value.matches(Regex("-?[0-9]+(\\.[0-9]+)?"))) {
                xml.append("<c r=\"").append(reference).append("\" t=\"n\"><v>")
                    .append(value).append("</v></c>")
            } else {
                xml.append("<c r=\"").append(reference).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(value).append("</t></is></c>")
            }
        }
        xml.append("</row>")
        zip.write(xml.toString().toByteArray(Charsets.UTF_8))
    }

    private fun columnName(column: Int): String {
        var value = column
        val result = StringBuilder()
        while (value > 0) {
            val remainder = (value - 1) % 26
            result.insert(0, ('A'.code + remainder).toChar())
            value = (value - 1) / 26
        }
        return result.toString()
    }

    private fun escapeXml(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch == '\t' || ch == '\n' || ch == '\r' || ch >= ' ') append(ch)
            }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun contentTypes(count: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        repeat(count) { index ->
            append("<Override PartName=\"/xl/worksheets/sheet${index + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        append("</Types>")
    }

    private fun workbookXml(sheets: List<Sheet>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { index, sheet ->
            append("<sheet name=\"").append(escapeXml(sheet.name)).append("\" sheetId=\"")
                .append(index + 1).append("\" r:id=\"rId").append(index + 1).append("\"/>")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRels(count: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        repeat(count) { index ->
            append("<Relationship Id=\"rId${index + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${index + 1}.xml\"/>")
        }
        append("</Relationships>")
    }
}
