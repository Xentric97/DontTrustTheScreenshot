package ng.verifier.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ng.verifier.engine.CheckResult
import ng.verifier.engine.Outcome

private val NAVY = Color(0xFF1F2A44)

@Composable
fun VerifierTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = NAVY,
            onPrimary = Color.White,
            background = Color(0xFFF7F8FA),
            surface = Color.White
        ),
        content = content
    )
}

@Composable
fun VerifierApp(viewModel: VerifyViewModel, onPickImage: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Header()
            val state = viewModel.state
            when (state) {
                is UiState.Working -> WorkingView()
                is UiState.Done -> ResultView(state, viewModel)
                is UiState.Failed -> FailedView(state.message, viewModel)
                is UiState.Idle -> {
                    if (viewModel.pendingUri != null) {
                        ImageReadyView(viewModel, onPickImage)
                    } else {
                        StartView(viewModel, onPickImage)
                    }
                }
            }
            Text(
                text = "Works offline. Nothing leaves this phone. " + viewModel.rulesLabel,
                fontSize = 14.sp,
                color = Color(0xFF555B66)
            )
        }
    }
}

@Composable
private fun Header() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Don't Trust the Screenshot", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = NAVY)
        Text(
            "Checks the look of a transfer screen or credit alert. It cannot tell you that money has arrived.",
            fontSize = 18.sp
        )
    }
}

@Composable
private fun SaleFields(viewModel: VerifyViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("About this sale (optional)", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Entering these helps the application compare the screen with your sale.", fontSize = 16.sp)
            OutlinedTextField(
                value = viewModel.amountText,
                onValueChange = { viewModel.amountText = it },
                label = { Text("Amount you expect (naira)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = viewModel.recipientText,
                onValueChange = { viewModel.recipientText = it },
                label = { Text("Name on your account") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StartView(viewModel: VerifyViewModel, onPickImage: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("How to use", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("1. Open the transfer screen or alert your customer shows you.", fontSize = 18.sp)
            Text("2. Share it to this application, or choose a picture below.", fontSize = 18.sp)
            Text("3. Read the result. Then always check your own account.", fontSize = 18.sp)
        }
    }
    SaleFields(viewModel)
    Button(
        onClick = onPickImage,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text("Choose a picture", fontSize = 20.sp)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Or paste the text of a credit alert", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = viewModel.alertText,
                onValueChange = { viewModel.alertText = it },
                label = { Text("Alert text") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = { viewModel.checkAlert() },
                enabled = viewModel.alertText.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Text("Check alert text", fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun ImageReadyView(viewModel: VerifyViewModel, onPickImage: () -> Unit) {
    val uri = viewModel.pendingUri ?: return
    val context = LocalContext.current
    val preview by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { loadPreview(context, uri) }
    }
    Text("Picture received", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    val bitmap = preview
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "The picture you shared",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
        )
    }
    SaleFields(viewModel)
    Button(
        onClick = { viewModel.checkImage() },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text("Check this picture", fontSize = 20.sp)
    }
    OutlinedButton(
        onClick = onPickImage,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Text("Choose a different picture", fontSize = 18.sp)
    }
    OutlinedButton(
        onClick = { viewModel.reset() },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Text("Start again", fontSize = 18.sp)
    }
}

@Composable
private fun WorkingView() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CircularProgressIndicator()
        Text("Checking on this phone...", fontSize = 20.sp)
    }
}

@Composable
private fun FailedView(message: String, viewModel: VerifyViewModel) {
    Text(message, fontSize = 20.sp)
    Text("Check your own account before you release goods or cash.", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Button(
        onClick = { viewModel.reset() },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text("Start again", fontSize = 20.sp)
    }
}

@Composable
private fun ResultView(done: UiState.Done, viewModel: VerifyViewModel) {
    val wording = Wording.forResult(done.result, done.isAlert)
    var showDetails by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(3.dp, wording.accent),
        colors = CardDefaults.cardColors(containerColor = wording.background)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(wording.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(wording.symbol, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    wording.headline,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = wording.accent,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(wording.body, fontSize = 18.sp)
        }
    }

    // This prompt is shown with every result, including "inconsistent".
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(2.dp, NAVY),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Text(
            wording.prompt,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp)
        )
    }

    OutlinedButton(
        onClick = { showDetails = !showDetails },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Text(if (showDetails) "Hide details" else "Show details", fontSize = 18.sp)
    }
    if (showDetails) {
        DetailsView(done)
    }

    Button(
        onClick = { viewModel.reset() },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text("Check another", fontSize = 20.sp)
    }
}

@Composable
private fun DetailsView(done: UiState.Done) {
    val result = done.result
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Checked in " + seconds(done.totalMillis) + " s (reading " + seconds(done.ocrMillis) +
                    " s, checks " + (result.engineMillis) + " ms). Text read with enough confidence: " +
                    Math.round(result.readFraction * 100f) + " per cent.",
                fontSize = 16.sp
            )
            if (result.checks.isEmpty()) {
                Text("No checks were applied.", fontSize = 16.sp)
            }
            for (check in result.checks) {
                Text(checkLine(check), fontSize = 16.sp)
            }
        }
    }
}

private fun seconds(millis: Long): String {
    val tenths = millis / 100L
    return (tenths / 10L).toString() + "." + (tenths % 10L).toString()
}

private fun checkLine(check: CheckResult): String {
    val mark = when (check.outcome) {
        Outcome.PASS -> "passed"
        Outcome.FAIL -> if (check.hard) "FAILED (hard)" else "FAILED (soft)"
        Outcome.NOT_RUN -> "not run"
    }
    return check.id + ": " + mark + " - " + check.detail
}

/** Loads a reduced-size copy of the picture just to show it on screen. The picture itself is never saved. */
private fun loadPreview(context: Context, uri: Uri, maxSide: Int = 900): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options()
        options.inSampleSize = sample
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }
}
