package org.schabi.newpipe.info_list.holder

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.Request
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.util.ImageViewerActivity
import org.schabi.newpipe.util.PicassoHelper
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Shows the pictures attached to a comment inside the comment itself: one picture at its own
 * shape, several as a row of squares. GIFs and animated WebPs play (Android 9 and newer).
 * Tapping opens the full-screen viewer.
 */
object CommentPictures {
    private const val TAG = "CommentPictures"
    private const val MAX_ROW = 3
    private const val MAX_CACHED_FILE = 4 * 1024 * 1024

    private val io = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    /** Downloaded files, so scrolling back does not download again; decoded per view. */
    private val files = object : LruCache<String, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    /** One entry per picture, each with every size the service offers. */
    private fun group(pictures: Collection<Image>): List<List<Image>> {
        // YouTube lists one picture in several sizes (same address up to its "=s…" suffix);
        // other services list separate pictures.
        val groups = LinkedHashMap<String, MutableList<Image>>()
        for (picture in pictures) {
            val url = picture.url
            val key = if (url.contains("ggpht.com") || url.contains("googleusercontent.com")) {
                url.substringBefore('=')
            } else {
                url
            }
            groups.getOrPut(key) { mutableListOf() }.add(picture)
        }
        return groups.values.toList()
    }

    /** The smallest size at least [targetPx] wide, else the largest. */
    private fun pick(sizes: List<Image>, targetPx: Int): Image {
        val known = sizes.filter { it.width > 0 }.sortedBy { it.width }
        return known.firstOrNull { it.width >= targetPx } ?: known.lastOrNull() ?: sizes.last()
    }

    /** Some services (Bilibili) give plain http addresses, which Android refuses to fetch. */
    private fun secure(url: String) =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    private fun largest(sizes: List<Image>): Image =
        sizes.filter { it.width > 0 }.maxByOrNull { it.width } ?: sizes.last()

    @JvmStatic
    fun bind(row: LinearLayout, pictures: Collection<Image>) {
        row.removeAllViews()
        val groups = group(pictures)
        if (groups.isEmpty()) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        val context = row.context
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val fullUrls = groups.map { secure(largest(it).url) }
        val label = context.getString(R.string.button_view_pictures, groups.size)

        if (groups.size == 1) {
            val sizes = groups[0]
            val width = dp(220)
            val any = sizes.firstOrNull { it.width > 0 && it.height > 0 }
            val height = if (any != null) {
                (width * any.height.toFloat() / any.width).roundToInt().coerceIn(dp(110), dp(300))
            } else {
                dp(165)
            }
            val image = picture(row, label) { open(row, fullUrls, 0) }
            row.addView(image, LinearLayout.LayoutParams(width, height))
            load(image, secure(pick(sizes, width).url), width)
            return
        }

        val side = dp(96)
        groups.take(MAX_ROW).forEachIndexed { index, sizes ->
            val cell = FrameLayout(context)
            val image = picture(cell, label) { open(row, fullUrls, index) }
            cell.addView(image, FrameLayout.LayoutParams(side, side))
            val more = groups.size - MAX_ROW
            if (index == MAX_ROW - 1 && more > 0) {
                cell.addView(TextView(context).apply {
                    text = "+$more"
                    textSize = 20f
                    setTextColor(0xFFFFFFFF.toInt())
                    gravity = Gravity.CENTER
                    setBackgroundColor(0x80000000.toInt())
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    rounded(this, dp(10))
                }, FrameLayout.LayoutParams(side, side))
            }
            row.addView(cell, LinearLayout.LayoutParams(side, side).apply {
                if (index > 0) marginStart = dp(6)
            })
            load(image, secure(pick(sizes, side).url), side)
        }
    }

    private fun picture(parent: View, label: String, onTap: () -> Unit) =
        ImageView(parent.context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0x22808080)
            contentDescription = label
            rounded(this, (10 * resources.displayMetrics.density).roundToInt())
            setOnClickListener { onTap() }
        }

    private fun rounded(view: View, radius: Int) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) =
                outline.setRoundRect(0, 0, v.width, v.height, radius.toFloat())
        }
        view.clipToOutline = true
    }

    private fun open(row: View, urls: List<String>, index: Int) =
        row.context.startActivity(ImageViewerActivity.intent(row.context, urls, index))

    private fun load(view: ImageView, url: String, targetPx: Int) {
        view.tag = url
        view.setImageDrawable(null)
        io.execute {
            val drawable = try {
                val bytes = files.get(url) ?: download(url)?.also {
                    if (it.size <= MAX_CACHED_FILE) files.put(url, it)
                }
                bytes?.let { decode(view, it, targetPx) }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't load a comment picture", e)
                null
            } ?: return@execute
            main.post {
                if (view.tag == url) {
                    view.setImageDrawable(drawable)
                    (drawable as? Animatable)?.start()
                }
            }
        }
    }

    private fun download(url: String): ByteArray? {
        val client = PicassoHelper.getImageClient() ?: return null
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            return if (response.isSuccessful) response.body?.bytes() else null
        }
    }

    /** Decodes at about [targetPx] wide; animated files stay animated on Android 9+. */
    private fun decode(view: View, bytes: ByteArray, targetPx: Int): Drawable? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            return ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                // decode at most twice the shown width: sharp, without wasting memory
                val maxW = targetPx * 2
                if (w > maxW && w > 0) {
                    decoder.setTargetSize(maxW, (h.toLong() * maxW / w).toInt().coerceAtLeast(1))
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx * 2) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return BitmapDrawable(view.resources, bitmap)
    }
}
