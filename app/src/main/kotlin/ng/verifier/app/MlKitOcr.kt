package ng.verifier.app

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ng.verifier.engine.OcrDocument
import ng.verifier.engine.TextBlock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device text recognition with the model bundled in the application (no download, no network).
 * This is the only class that knows about ML Kit, so another recogniser can be swapped in
 * (Chapter Three, Section 3.6.2).
 */
class MlKitOcr {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun read(context: Context, uri: Uri): OcrDocument {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
        return suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { text -> continuation.resume(toDocument(text)) }
                .addOnFailureListener { error -> continuation.resumeWithException(error) }
        }
    }

    private fun toDocument(text: Text): OcrDocument {
        val blocks = ArrayList<TextBlock>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                blocks.add(
                    TextBlock(
                        text = line.text,
                        left = box.left.toFloat(),
                        top = box.top.toFloat(),
                        right = box.right.toFloat(),
                        bottom = box.bottom.toFloat(),
                        confidence = line.confidence
                    )
                )
            }
        }
        return OcrDocument(blocks)
    }
}
