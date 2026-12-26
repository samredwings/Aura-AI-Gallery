package ai.sakana.aura.gallery.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope

@Composable
fun ImageStudioScreen(
    viewModel: ImageStudioViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var isVideoMode by rememberSaveable { mutableStateOf(false) }
    var isSpaceEditMode by rememberSaveable { mutableStateOf(false) }
    var spaceBackend by rememberSaveable { mutableStateOf("QWEN_FLUX") }
    var noctQSize by rememberSaveable { mutableStateOf("Square · 1024 × 1024") }
    var qwenAdultConsent by rememberSaveable { mutableStateOf(false) }
    val isNoctQMode = isSpaceEditMode && spaceBackend == "NOCT_Q"
    var sourceImageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var modelId by rememberSaveable { mutableStateOf("stabilityai/stable-diffusion-3-medium-diffusers") }
    var prompt by rememberSaveable { mutableStateOf("") }
    var negativePrompt by rememberSaveable { mutableStateOf("") }
    var tokenDraft by remember { mutableStateOf("") }
    var resolution by rememberSaveable { mutableIntStateOf(768) }
    var steps by rememberSaveable { mutableIntStateOf(28) }
    var guidance by rememberSaveable { mutableFloatStateOf(3.5f) }
    var frames by rememberSaveable { mutableIntStateOf(49) }
    var showConsent by rememberSaveable { mutableStateOf(false) }
    var showTokenEntry by rememberSaveable { mutableStateOf(false) }
    val sourceImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        sourceImageUri = uri?.toString()
        qwenAdultConsent = false
    }

    LaunchedEffect(state.savedUri) {
        if (state.savedUri != null) onSaved()
    }

    Column(
        Modifier.fillMaxSize().background(AuraTokens.Void),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { tokenDraft = ""; onBack() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper)
            }
            Column(Modifier.weight(1f)) {
                Text("IMAGE STUDIO", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(when { isVideoMode -> "IMAGE-TO-VIDEO · FAL INFERENCE"; isNoctQMode -> "NOCT-Q · TEXT / REFERENCE IMAGE"; isSpaceEditMode -> "QWEN + FLUX · PHOTO EDIT"; else -> "TEXT-TO-IMAGE · HUGGING FACE" }, color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
            }
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.AuraA, modifier = Modifier.size(22.dp))
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !isVideoMode && !isSpaceEditMode,
                    onClick = {
                        isVideoMode = false
                        isSpaceEditMode = false
                        modelId = "stabilityai/stable-diffusion-3-medium-diffusers"
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                ) { Text("TEXT → IMAGE", fontSize = 9.sp) }
                SegmentedButton(
                    selected = isVideoMode,
                    onClick = {
                        isVideoMode = true
                        isSpaceEditMode = false
                        modelId = "Wan-AI/Wan2.2-I2V-A14B"
                    },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                ) { Text("IMAGE → VIDEO", fontSize = 9.sp) }
                SegmentedButton(
                    selected = isSpaceEditMode,
                    onClick = {
                        isVideoMode = false
                        isSpaceEditMode = true
                    },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                ) { Text("PHOTO EDIT", fontSize = 9.sp) }
            }
            if (isSpaceEditMode) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isNoctQMode,
                        onClick = { spaceBackend = "QWEN_FLUX"; qwenAdultConsent = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("QWEN + FLUX", fontSize = 9.sp) }
                    SegmentedButton(
                        selected = isNoctQMode,
                        onClick = { spaceBackend = "NOCT_Q" },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("NOCT-Q", fontSize = 9.sp) }
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface2),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = AuraTokens.AuraA)
                        Spacer(Modifier.size(8.dp))
                        Text("CLOUD PRIVACY", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp)
                    }
                    Text(
                        when {
                            isVideoMode -> "Image-to-video sends only the photo you select to the Hugging Face Fal queue. The source photo is prepared without location metadata; the generated MP4 is saved separately."
                            isNoctQMode -> "Noct-Q can generate from a text prompt or use an optional reference photo for guided edits. The selected reference and prompt are sent to Hugging Face Spaces. The upstream model is licensed for non-commercial research use."
                            isSpaceEditMode -> "Photo Edit sends the selected photo and prompt to AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16. Its upstream service requires confirmation that you are 18+ and that all pictured adults have consented. The original photo is never overwritten."
                            else -> "Text-to-image sends only your prompt and generation settings to Hugging Face Inference. No gallery photo or mask is uploaded."
                        },
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 11.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (state.isTokenConfigured) "TOKEN STORED ENCRYPTED ON DEVICE" else "HUGGING FACE TOKEN NOT CONFIGURED",
                            color = if (state.isTokenConfigured) AuraTokens.AuraA else AuraTokens.PaperFaint,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { if (showTokenEntry) tokenDraft = ""; showTokenEntry = !showTokenEntry }) {
                            Text(if (showTokenEntry) "CLOSE" else if (state.isTokenConfigured) "REPLACE TOKEN" else "ADD TOKEN", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                    }
                    if (showTokenEntry || !state.isTokenConfigured) {
                        OutlinedTextField(
                            value = tokenDraft,
                            onValueChange = { tokenDraft = it.take(256) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Hugging Face access token") },
                            placeholder = { Text("hf_…") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.saveToken(tokenDraft); tokenDraft = ""; showTokenEntry = false },
                                enabled = tokenDraft.isNotBlank() && state.secureStorageError == null,
                                colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.AuraA, contentColor = AuraTokens.InkOnAccent),
                            ) { Text("SAVE SECURELY", fontFamily = JetBrainsMono, fontSize = 8.sp) }
                            if (state.isTokenConfigured) {
                                TextButton(onClick = viewModel::removeToken) { Text("REMOVE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                            }
                        }
                    } else if (state.isTokenConfigured) {
                        TextButton(onClick = viewModel::removeToken) { Text("Remove saved token", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp) }
                    }
                    if (state.secureStorageError != null) {
                        Text(state.secureStorageError.orEmpty(), color = AuraTokens.ErrorSoft, fontFamily = Manrope, fontSize = 10.sp)
                        TextButton(onClick = viewModel::retrySecureStorage) { Text("RETRY SECURE STORAGE", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    }
                }
            }

            if (isVideoMode || isSpaceEditMode) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(if (isNoctQMode) "REFERENCE IMAGE · OPTIONAL" else "SOURCE IMAGE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    OutlinedButton(
                        onClick = { sourceImagePicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isGenerating,
                    ) {
                        Text(if (sourceImageUri == null) { if (isNoctQMode) "ADD OPTIONAL REFERENCE PHOTO" else "CHOOSE SOURCE PHOTO" } else "CHANGE SOURCE PHOTO", fontFamily = JetBrainsMono, fontSize = 9.sp)
                    }
                    sourceImageUri?.let { uri ->
                        AsyncImage(
                            model = uri,
                            contentDescription = if (isNoctQMode) "Selected Noct-Q reference image" else if (isSpaceEditMode) "Selected photo-edit source" else "Selected image-to-video source",
                            modifier = Modifier.fillMaxWidth().height(150.dp),
                            contentScale = ContentScale.Fit,
                        )
                        Text(if (isNoctQMode) "Add a photo for reference-guided editing, or leave this empty for text-to-image." else "Only this selected photo is uploaded after you confirm the operation.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
                    }
                }
            }
            if (isSpaceEditMode && !isNoctQMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = qwenAdultConsent,
                        onCheckedChange = { qwenAdultConsent = it },
                        enabled = !state.isGenerating,
                    )
                    Text(
                        "I am 18+ and will use only images of consenting adults. Required by this Hugging Face Space.",
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 10.sp,
                    )
                }
            }
            if (!isSpaceEditMode) {
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it.take(200) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Hugging Face model ID") },
                    singleLine = true,
                )
            }
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it.take(if (isNoctQMode) 4_000 else 2_000) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(when { isVideoMode -> "Describe the motion"; isNoctQMode -> "Describe the image or reference edit"; isSpaceEditMode -> "Describe how to edit this photo"; else -> "Describe the image" }) },
                placeholder = { Text(when { isVideoMode -> "A slow cinematic camera move, natural subject motion…"; isNoctQMode -> "Write a full-sentence scene or describe changes to the reference…"; isSpaceEditMode -> "Change the outfit to black, remove an object, adjust lighting…"; else -> "A cinematic scene at golden hour…" }) },
                minLines = 4,
                maxLines = 7,
            )
            if (!isSpaceEditMode) {
                OutlinedTextField(
                    value = negativePrompt,
                    onValueChange = { negativePrompt = it.take(if (isNoctQMode) 4_000 else 1_000) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Negative prompt (optional)") },
                    minLines = 2,
                    maxLines = 4,
                )
            }

            if (!isVideoMode && (!isSpaceEditMode || isNoctQMode)) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("OUTPUT SIZE · ${resolution} × $resolution", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                if (isNoctQMode) {
                    Text("NOCT-Q CANVAS · $noctQSize", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(
                            "Square" to "Square · 1024 × 1024",
                            "Portrait" to "Portrait · 1024 × 1536",
                            "Landscape" to "Landscape · 1536 × 1024",
                        ).forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = noctQSize == option.second,
                                onClick = { noctQSize = option.second },
                                shape = SegmentedButtonDefaults.itemShape(index, 3),
                            ) { Text(option.first, fontSize = 9.sp) }
                        }
                    }
                } else {
                    Text("OUTPUT SIZE · ${resolution} × $resolution", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(512, 768, 1024).forEachIndexed { index, value ->
                            SegmentedButton(
                                selected = resolution == value,
                                onClick = { resolution = value },
                                shape = SegmentedButtonDefaults.itemShape(index, 3),
                            ) { Text(value.toString(), fontSize = 11.sp) }
                        }
                    }
                }
            }
            if (isVideoMode) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("VIDEO LENGTH · $frames FRAMES", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        Spacer(Modifier.weight(1f))
                    }
                    Slider(value = frames.toFloat(), onValueChange = { frames = it.toInt().coerceIn(17, 81) }, valueRange = 17f..81f, steps = 15)
                }
            }
            if (!isSpaceEditMode || isNoctQMode) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val stepMin = 10
                val stepMax = if (isVideoMode) 40 else 50
                val displayedSteps = steps.coerceIn(stepMin, stepMax)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("INFERENCE STEPS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    Spacer(Modifier.weight(1f))
                    Text("$displayedSteps", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 9.sp)
                }
                Slider(
                    value = displayedSteps.toFloat(),
                    onValueChange = { steps = it.toInt().coerceIn(stepMin, stepMax) },
                    valueRange = stepMin.toFloat()..stepMax.toFloat(),
                    steps = if (isNoctQMode) 39 else if (isVideoMode) 5 else 7,
                )
            }
            if (!isSpaceEditMode) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val guidanceRange = 0f..15f
                val displayedGuidance = guidance.coerceIn(guidanceRange.start, guidanceRange.endInclusive)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("GUIDANCE SCALE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${"%.1f".format(displayedGuidance)}", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 9.sp)
                }
                Slider(value = displayedGuidance, onValueChange = { guidance = it }, valueRange = guidanceRange)
            }

            Button(
                onClick = { showConsent = true },
                enabled = state.isTokenConfigured && !state.isGenerating && prompt.isNotBlank() &&
                    (!isVideoMode && !isSpaceEditMode || isNoctQMode || sourceImageUri != null) &&
                    (!isSpaceEditMode || isNoctQMode || qwenAdultConsent),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.AuraA, contentColor = AuraTokens.InkOnAccent),
            ) {
                if (state.isGenerating) {
                    CircularProgressIndicator(Modifier.size(17.dp), color = AuraTokens.InkOnAccent, strokeWidth = 2.dp)
                    Spacer(Modifier.size(9.dp))
                    Text("GENERATING…", fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                } else {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(when { isVideoMode -> "GENERATE VIDEO FROM SELECTED PHOTO"; isNoctQMode -> if (sourceImageUri == null) "GENERATE WITH NOCT-Q" else "EDIT REFERENCE WITH NOCT-Q"; isSpaceEditMode -> "EDIT PHOTO WITH QWEN + FLUX"; else -> "GENERATE WITH HUGGING FACE" }, fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, fontSize = 9.sp)
                }
            }

            if (state.isGenerating) {
                TextButton(
                    onClick = viewModel::cancelGeneration,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("CANCEL GENERATION", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
            }
            if (state.error != null) {
                Text(state.error.orEmpty(), color = AuraTokens.ErrorSoft, fontFamily = Manrope, fontSize = 11.sp)
            }
            if (state.status != null) {
                Text(state.status.orEmpty(), color = AuraTokens.AuraA, fontFamily = Manrope, fontSize = 10.sp)
            }
            if (state.savedUri != null) {
                Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.savedIsVideo) {
                            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Movie, contentDescription = null, tint = AuraTokens.AuraA, modifier = Modifier.size(44.dp))
                            }
                        } else {
                            AsyncImage(
                                model = state.savedUri,
                                contentDescription = "Generated image",
                                modifier = Modifier.fillMaxWidth().height(260.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (state.savedIsVideo) "SAVED AS A NEW GALLERY VIDEO" else "SAVED AS A NEW GALLERY IMAGE", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = onOpenGallery) { Text("OPEN GALLERY", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            icon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = AuraTokens.AuraA) },
            title = { Text(when { isVideoMode -> "Upload selected photo and generate video?"; isNoctQMode -> "Send request to Noct-Q?"; isSpaceEditMode -> "Upload selected photo for AI editing?"; else -> "Send prompt to Hugging Face?" }) },
            text = {
                Text(
                    when {
                        isVideoMode -> "Aura will upload only the photo you selected, your motion prompt and the video settings to the Hugging Face Fal provider. The generated MP4 is saved separately; your source photo is never modified. Provider quotas or charges may apply."
                        isNoctQMode -> if (sourceImageUri == null) "Aura will send your prompt and generation settings to the Noct-Q Hugging Face Space. No photo is uploaded. The upstream model is licensed for non-commercial research use and uses your account's Space/ZeroGPU quota." else "Aura will upload only your selected reference photo and send your prompt/settings to the Noct-Q Hugging Face Space. The generated result is saved as a separate gallery image; the original is unchanged. The upstream model is licensed for non-commercial research use."
                        isSpaceEditMode -> "Aura will upload the selected photo and your edit prompt to AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16. Its upstream Space requires your confirmation that you are 18+ and that all pictured adults have consented. Hugging Face uses your Space/ZeroGPU quota. Aura saves a separate result and never overwrites the source."
                        else -> "Aura will send the prompt, negative prompt and generation settings to the Hugging Face Inference provider. No existing gallery image is uploaded in this operation. The provider may apply account quotas or charges."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConsent = false
                        if (isVideoMode) {
                            viewModel.generateVideo(
                                sourceImageUri = requireNotNull(sourceImageUri),
                                request = ImageToVideoRequest(
                                    modelId = modelId,
                                    prompt = prompt,
                                    negativePrompt = negativePrompt,
                                    frames = frames,
                                    steps = steps.coerceAtMost(40),
                                    guidanceScale = guidance.coerceIn(1f, 12f),
                                ),
                            )
                        } else if (isNoctQMode) {
                            val dimensions = when (noctQSize) {
                                "Portrait · 1024 × 1536" -> 1024 to 1536
                                "Landscape · 1536 × 1024" -> 1536 to 1024
                                else -> 1024 to 1024
                            }
                            viewModel.generateWithNoctQ(
                                sourceImageUri = sourceImageUri,
                                prompt = prompt,
                                steps = steps.coerceIn(10, 50),
                                width = dimensions.first,
                                height = dimensions.second,
                            )
                        } else if (isSpaceEditMode) {
                            viewModel.editWithSpace(
                                sourceImageUri = requireNotNull(sourceImageUri),
                                prompt = prompt,
                                adultConsentConfirmed = qwenAdultConsent,
                            )
                        } else {
                            viewModel.generate(
                                ImageStudioRequest(
                                    modelId = modelId,
                                    prompt = prompt,
                                    negativePrompt = negativePrompt,
                                    width = resolution,
                                    height = resolution,
                                    steps = steps,
                                    guidanceScale = guidance,
                                    seed = null,
                                ),
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.AuraA, contentColor = AuraTokens.InkOnAccent),
                ) { Text("SEND & GENERATE") }
            },
            dismissButton = { TextButton(onClick = { showConsent = false }) { Text("CANCEL") } },
        )
    }
}
