package com.qiqi.agent.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.qiqi.agent.data.Bot
import com.qiqi.agent.data.BotFiles
import com.qiqi.agent.data.BotMood
import java.io.File
import java.io.FileOutputStream

object FaceShare {
    data class Palette(val id: String, val background: Int, val accent: Int, val mood: BotMood)

    val palettes = listOf(
        Palette("rose", 0xFFF9D9E3.toInt(), 0xFFB5476A.toInt(), BotMood.IDLE),
        Palette("sky", 0xFFD6E6FA.toInt(), 0xFF2F5FA8.toInt(), BotMood.WORKING),
        Palette("sun", 0xFFFBEFC7.toInt(), 0xFF9A6B12.toInt(), BotMood.WAITING),
        Palette("lilac", 0xFFE4DDF7.toInt(), 0xFF5D44A6.toInt(), BotMood.HAPPY),
        Palette("mint", 0xFFD9F0DF.toInt(), 0xFF2E7D4F.toInt(), BotMood.ERROR),
    )

    const val WIDTH = 1080
    const val HEIGHT = 1350

    fun render(context: Context, bot: Bot, palette: Palette, scale: Float = 1f): Bitmap {
        val width = (WIDTH * scale).toInt().coerceAtLeast(1)
        val height = (HEIGHT * scale).toInt().coerceAtLeast(1)
        val unit = width / WIDTH.toFloat()
        val card = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        canvas.drawColor(palette.background)

        val faceFile = BotFiles.moodImage(context, bot.id, palette.mood)
        val poster = BotFiles.moodPoster(context, bot.id, palette.mood)
        val selected = when {
            faceFile.isFile -> faceFile
            poster.isFile -> poster
            BotFiles.ownClipPoster(context, bot.id).isFile -> BotFiles.ownClipPoster(context, bot.id)
            bot.avatarImage?.let(::File)?.isFile == true -> File(bot.avatarImage!!)
            else -> null
        }
        val face = selected?.let { BitmapFactory.decodeFile(it.path) }
        val faceArea = RectF(150f * unit, 405f * unit, 930f * unit, 1185f * unit)
        if (face != null) {
            val sourceRatio = face.width / face.height.toFloat()
            val target = RectF(faceArea)
            if (sourceRatio > 1f) {
                target.bottom = target.top + target.width() / sourceRatio
            } else {
                target.right = target.left + target.height() * sourceRatio
            }
            target.offset((faceArea.width() - target.width()) / 2f, (faceArea.height() - target.height()) / 2f)
            val radius = 50f * unit
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x22000000
                setShadowLayer(28f * unit, 0f, 14f * unit, 0x22000000)
            }
            canvas.drawRoundRect(RectF(target).apply { offset(0f, 14f * unit) }, radius, radius, shadow)
            val clip = Path().apply { addRoundRect(target, radius, radius, Path.Direction.CW) }
            val backing = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawRoundRect(target, radius, radius, backing)
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(face, null, target, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
            face.recycle()
        } else {
            val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 440f * unit
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(bot.avatar, width / 2f, 960f * unit, text)
        }

        val name = bot.name.ifBlank { "这个 Bot" }
        val bubbleText = "我是$name，很高兴认识你。"
        val bubblePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1B1B1F.toInt()
            textSize = 46f * unit
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val textWidth = (width - 220f * unit).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(bubbleText, 0, bubbleText.length, bubblePaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.2f)
            .build()
        val padX = 48f * unit
        val padY = 38f * unit
        val bubbleWidth = minOf(width - 120f * unit, layout.width + 2f * padX)
        val bubbleHeight = layout.height + 2f * padY
        val bubble = RectF((width - bubbleWidth) / 2f, 120f * unit, (width + bubbleWidth) / 2f, 120f * unit + bubbleHeight)
        canvas.drawRoundRect(
            bubble,
            42f * unit,
            42f * unit,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                setShadowLayer(18f * unit, 0f, 6f * unit, 0x22000000)
            },
        )
        val tail = Path().apply {
            moveTo(width / 2f - 28f * unit, bubble.bottom - 2f)
            lineTo(width / 2f, bubble.bottom + 35f * unit)
            lineTo(width / 2f + 28f * unit, bubble.bottom - 2f)
            close()
        }
        canvas.drawPath(tail, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.save()
        canvas.translate(bubble.left + padX, bubble.top + padY)
        layout.draw(canvas)
        canvas.restore()

        canvas.drawText(
            "七七 · Bot 形象",
            72f * unit,
            height - 100f * unit,
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.accent
                textSize = 40f * unit
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            },
        )
        canvas.drawText(
            "和你的 AI 伙伴打个招呼",
            72f * unit,
            height - 50f * unit,
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99000000.toInt()
                textSize = 27f * unit
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            },
        )
        return card
    }

    fun share(context: Context, bot: Bot, palette: Palette) {
        val bitmap = render(context, bot, palette)
        val dir = File(context.cacheDir, "face-share").apply { mkdirs() }
        val file = File(dir, "qiqi-${bot.id}-${palette.id}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "我是${bot.name.ifBlank { "这个 Bot" }}，很高兴认识你。")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享形象卡片").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
