package eu.fliegendewurst.triliumdroid.service

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import eu.fliegendewurst.triliumdroid.R
import eu.fliegendewurst.triliumdroid.data.Note

/**
 * Exports binary content (file / image attachments, file-type notes) to the app cache and hands
 * it to another app. TriliumDroid's WebView cannot render PDFs, archives, office documents, etc.,
 * so such content is opened with an external viewer or shared as a stream instead.
 */
object AttachmentOpener {
	private const val TAG = "AttachmentOpener"
	private const val CACHE_SUBDIR = "attachments"

	/**
	 * Writes [content] to a cache file named after [note] and returns a shareable content Uri.
	 */
	fun cacheContentUri(context: Context, note: Note, content: ByteArray): Uri =
		cacheContentUri(context, note.title(), note.mime, content)

	/**
	 * Writes [content] to a cache file named [fileName] (extension derived from [mime] if needed)
	 * and returns a shareable content Uri backed by
	 * [eu.fliegendewurst.triliumdroid.TriliumFileProvider].
	 */
	fun cacheContentUri(context: Context, fileName: String, mime: String, content: ByteArray): Uri {
		val dir = java.io.File(context.cacheDir, CACHE_SUBDIR)
		dir.mkdirs()
		val file = java.io.File(dir, safeFileName(fileName, mime))
		file.writeBytes(content)
		return FileProvider.getUriForFile(context, context.packageName + ".provider", file)
	}

	/** Opens a file-type note's content in an external app via ACTION_VIEW. */
	fun openExternally(context: Context, note: Note, content: ByteArray) =
		openExternally(context, note.title(), note.mime, content)

	/**
	 * Opens [content] in an external app via ACTION_VIEW. Shows a toast when no app on the device
	 * can handle [mime].
	 */
	fun openExternally(context: Context, fileName: String, mime: String, content: ByteArray) {
		val viewIntent = Intent(Intent.ACTION_VIEW).apply {
			setDataAndType(cacheContentUri(context, fileName, mime, content), mime)
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		try {
			context.startActivity(Intent.createChooser(viewIntent, fileName))
		} catch (ex: ActivityNotFoundException) {
			Log.w(TAG, "no external app for MIME $mime", ex)
			Toast.makeText(context, R.string.attachment_no_app, Toast.LENGTH_LONG).show()
		}
	}

	/** Derives a safe on-disk file name from [fileName], keeping a correct extension for [mime]. */
	private fun safeFileName(fileName: String, mime: String): String {
		val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "attachment" }
		val ext = extensionFor(mime)
		return if (ext != null && !safe.endsWith(".$ext", ignoreCase = true)) {
			"$safe.$ext"
		} else {
			safe
		}
	}

	/** Best-effort file extension for a MIME type, so external apps recognize the file. */
	private fun extensionFor(mime: String): String? =
		when (mime.substringBefore(';').trim()) {
			"application/pdf" -> "pdf"
			"application/zip" -> "zip"
			"application/json" -> "json"
			"text/plain" -> "txt"
			"text/csv" -> "csv"
			else -> mime.substringAfterLast('/').takeIf { it.isNotBlank() && it.length <= 5 }
		}
}
