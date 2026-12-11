package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.itextpdf.kernel.pdf.PdfDocument
import com.itextpdf.kernel.pdf.PdfReader
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor
import com.itextpdf.kernel.pdf.canvas.parser.listener.SimpleTextExtractionStrategy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

data class ParsedDocumentResult(
    val fileName: String,
    val extractedText: String
)

object DocumentParser {

    suspend fun parseUri(context: Context, uri: Uri): ParsedDocumentResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = resolveFileName(context, uri)
        val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
        val lowerName = fileName.lowercase()

        val isPdf = lowerName.endsWith(".pdf") || mimeType == "application/pdf"
        val isTxt = lowerName.endsWith(".txt") || mimeType.startsWith("text/plain")

        if (!isPdf && !isTxt) {
            throw UnsupportedFileException()
        }

        val text = if (isTxt) {
            resolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    reader.readText().removePrefix("\uFEFF").trim()
                }
            } ?: throw IllegalStateException("Dosya açılamadı")
        } else {
            resolver.openInputStream(uri)?.use { stream ->
                PdfReader(stream).use { pdfReader ->
                    PdfDocument(pdfReader).use { pdfDoc ->
                        val pageCount = pdfDoc.numberOfPages
                        val builder = StringBuilder()
                        for (page in 1..pageCount) {
                            val pageText = PdfTextExtractor.getTextFromPage(
                                pdfDoc.getPage(page),
                                SimpleTextExtractionStrategy()
                            )
                            if (pageText.isNotBlank()) {
                                if (builder.isNotEmpty()) builder.append("\n\n")
                                builder.append(pageText.trim())
                            }
                        }
                        builder.toString().trim()
                    }
                }
            } ?: throw IllegalStateException("PDF dosyası açılamadı")
        }

        ParsedDocumentResult(
            fileName = fileName,
            extractedText = text
        )
    }

    suspend fun parseTextOrMarkdownUri(context: Context, uri: Uri): ParsedDocumentResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = resolveFileName(context, uri)
        val mimeType = resolver.getType(uri)?.lowercase().orEmpty()
        val lowerName = fileName.lowercase()

        val isSupported = lowerName.endsWith(".html") ||
            lowerName.endsWith(".htm") ||
            lowerName.endsWith(".md") ||
            lowerName.endsWith(".markdown") ||
            lowerName.endsWith(".txt") ||
            mimeType.startsWith("text/") ||
            mimeType == "application/xhtml+xml"

        if (!isSupported) {
            throw UnsupportedFileException()
        }

        val text = resolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                reader.readText().removePrefix("\uFEFF").trim()
            }
        } ?: throw IllegalStateException("Dosya açılamadı")

        ParsedDocumentResult(
            fileName = fileName,
            extractedText = text
        )
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "belge"
    }
}

class UnsupportedFileException : IllegalArgumentException("Yalnızca .txt ve .pdf dosyaları desteklenmektedir")
