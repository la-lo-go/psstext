package dev.lalogo.psstext.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.LruCache
import android.util.Patterns
import android.view.textclassifier.TextClassification
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextClassifier
import android.view.textclassifier.TextLinks
import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import dev.lalogo.psstext.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Smart links in a transcript: dates, addresses, phone numbers, emails and URLs (docs/LINKS-FAILURES.md).
 * The system TextClassifier runs on the device (L10). Links are plain spans plus one tap handler: a LinkAnnotation for
 * each link would fight the tap handler of the word seek (L6).
 */

/** The chars of a link and the way to open them. */
class SmartLink(val range: IntRange, val open: suspend (Context) -> Unit)

/** Links of [text]. Empty at first: the classifier runs off the main thread (L1). */
@Composable
fun rememberSmartLinks(text: String, enabled: Boolean = true): List<SmartLink> {
    val context = LocalContext.current.applicationContext
    val links by produceState(cache.get(text).orEmpty().takeIf { enabled }.orEmpty(), text, enabled) {
        if (!enabled) return@produceState
        value = cache.get(text) ?: withContext(Dispatchers.Default) { findLinks(context, text) }.also { cache.put(text, it) }
    }
    return links
}

/** The style of a link: primary color and underline, on top of the other styles (L4). */
@Composable
fun linkStyle() = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)

fun AnnotatedString.Builder.addLinks(links: List<SmartLink>, style: SpanStyle) =
    links.forEach { if (it.range.last < length) addStyle(style, it.range.first, it.range.last + 1) }

/** The link at a char offset of the text, if any. */
fun List<SmartLink>.at(offset: Int): SmartLink? = firstOrNull { offset in it.range }

/** Opens a tapped link. For text with no other tap action. */
@Composable
fun Modifier.linkTaps(links: List<SmartLink>, layout: () -> TextLayoutResult?): Modifier {
    if (links.isEmpty()) return this
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return pointerInput(links) {
        detectTapGestures { point ->
            val offset = layout()?.getOffsetForPosition(point) ?: return@detectTapGestures
            links.at(offset)?.let { link -> scope.launch { link.open(context) } }
        }
    }
}

private val cache = LruCache<String, List<SmartLink>>(CACHE_SIZE)
private const val CACHE_SIZE = 64
private const val MIN_PHONE_DIGITS = 7

private fun findLinks(context: Context, text: String): List<SmartLink> {
    val classifier = context.getSystemService(TextClassificationManager::class.java)?.textClassifier
    val found = classifier?.let { c -> runCatching { systemLinks(c, text) }.getOrNull() }.orEmpty()
    return found.ifEmpty { patternLinks(text) }
}

private fun systemLinks(classifier: TextClassifier, text: String): List<SmartLink> {
    val cut = text.take(classifier.maxGenerateLinksTextLength)
    val types = listOf(TextClassifier.TYPE_DATE, TextClassifier.TYPE_DATE_TIME)
    val request = TextLinks.Request.Builder(cut).setEntityConfig(TextClassifier.EntityConfig.create(null, types, null)).build()
    return classifier.generateLinks(request).links.map { link ->
        SmartLink(link.start until link.end) { ctx -> openClassified(ctx, classifier, cut, link.start, link.end) }
    }
}

/** The first action of the classification is the main one (add to calendar, open in Maps, call). */
private suspend fun openClassified(context: Context, classifier: TextClassifier, text: String, start: Int, end: Int) {
    val action = withContext(Dispatchers.Default) {
        runCatching { classifier.classifyText(TextClassification.Request.Builder(text, start, end).build()).actions.firstOrNull() }.getOrNull()
    }
    val sent = action?.let { runCatching { it.actionIntent.send() }.isSuccess } == true
    if (!sent) noApp(context)
}

/** L2: no link from the system. URLs, emails and phone numbers only. */
private fun patternLinks(text: String): List<SmartLink> {
    val links = mutableListOf<SmartLink>()
    fun scan(pattern: java.util.regex.Pattern, intent: (String) -> Intent?) {
        val m = pattern.matcher(text)
        while (m.find()) {
            val value = m.group()
            if (links.any { m.start() in it.range }) continue
            val target = intent(value) ?: continue
            links += SmartLink(m.start() until m.end()) { ctx -> openIntent(ctx, target) }
        }
    }
    scan(Patterns.EMAIL_ADDRESS) { Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$it")) }
    scan(Patterns.WEB_URL) { Intent(Intent.ACTION_VIEW, Uri.parse(if (it.contains("://")) it else "https://$it")) }
    scan(Patterns.PHONE) { phone -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).takeIf { phone.count(Char::isDigit) >= MIN_PHONE_DIGITS } }
    return links.sortedBy { it.range.first }
}

private fun openIntent(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        noApp(context)
    }
}

private fun noApp(context: Context) = Toast.makeText(context, R.string.link_no_app, Toast.LENGTH_SHORT).show()
