ght - 1.dp.toPx()), 1.dp.toPx())
            }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(hint, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
            if (!enabled) Text("COMING SOON", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.7.sp)
        }
        Switch(checked = enabled, onCheckedChange = null, enabled = enabled)
    }
}


@Composable
private fun AuraAgentSettingsSection(
    state: LocalAgentUiState,
    onMemoryEnabledChange: (Boolean) -> Unit,
    onResponseStyleChange: (AgentResponseStyle) -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onClearMemories: () -> Unit,
    onSetSkillEnabled: (String, Boolean) -> Unit,
    onIdleUnloadSecondsChange: (Int) -> Unit,
    onImportCustomModel: (Uri) -> Unit,
    onUseBuiltInModel: () -> Unit,
    onRemoveCustomModel: () -> Unit,
    onUnloadModel: () -> Unit,
) {
    var memoryDraft by remember { mutableStateOf("") }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportCustomModel(uri)
    }
    var confirmClearMemory by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), color = AuraTokens.Surface1,
        shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Saved memory", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Manual notes only; Aura never auto-saves facts from chats. Memory is off by default.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                }
                Switch(checked = state.memoryEnabled, onCheckedChange = onMemoryEnabledChange)
            }
            Text(if (state.memoryEnabled) "Memory is enabled. Your saved notes may be included in requests sent to the on-device model." else "Saved notes stay on this device and are not included in agent requests while memory is off. Do not store passwords or secrets here.",
                color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            Text("RESPONSE STYLE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgentResponseStyle.entries.forEach { style ->
                    FilterChip(selected = state.responseStyle == style, onClick = { onResponseStyleChange(style) },
                        label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }, fontFamily = Manrope, fontSize = 9.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AuraTokens.Safelight.copy(alpha = 0.18f),
                            selectedLabelColor = AuraTokens.Safelight, labelColor = AuraTokens.PaperMuted))
                }
            }
            HorizontalDivider(color = AuraTokens.Hairline)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("MEMORY NOTES", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Text("${state.memories.size}/${AgentMemoryPolicy.MAX_SAVED_MEMORIES} saved · ${AgentMemoryPolicy.MAX_MEMORY_LENGTH} characters per note", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
                if (state.memories.isNotEmpty()) TextButton(onClick = { confirmClearMemory = true }) { Text("CLEAR ALL", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
            }
            OutlinedTextField(value = memoryDraft, onValueChange = { memoryDraft = it.take(AgentMemoryPolicy.MAX_MEMORY_LENGTH) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                label = { Text("Add a note for Aura") },
                placeholder = { Text("For example: Prefer metric units and concise answers.") },
                supportingText = { Text("${memoryDraft.length}/${AgentMemoryPolicy.MAX_MEMORY_LENGTH}") },
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AuraTokens.Safelight, unfocusedBorderColor = AuraTokens.Hairline,
                    focusedLabelColor = AuraTokens.Safelight, unfocusedLabelColor = AuraTokens.PaperFaint))
            Button(onClick = { onAddMemory(memoryDraft); memoryDraft = "" },
                enabled = memoryDraft.isNotBlank() && state.memories.size < AgentMemoryPolicy.MAX_SAVED_MEMORIES,
                colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void)) {
                Text("SAVE MEMORY NOTE", fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
            if (state.memories.isEmpty()) Text("No saved memory notes yet.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
            else state.memories.forEach { memory ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(memory.content, Modifier.weight(1f), color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                    IconButton(onClick = { onDeleteMemory(memory.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete memory note", tint = AuraTokens.PaperFaint)
                    }
                }
            }
            
            HorizontalDivider(color = AuraTokens.Hairline)
            Text("LOCAL LANGUAGE MODEL", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Text(
                state.selectedModelName + " · " + if (state.selectedModelSizeBytes > 0L) Formatter.formatShortFileSize(LocalContext.current, state.selectedModelSizeBytes) else if (state.selectedModelIsCustom) "missing file" else AgentModelCatalog.LOCAL_LLM.approximateSizeLabel,
                color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp,
            )
            Text(
                state.modelRuntimeStatus ?: if (state.isModelReady) "Loaded · CPU · local only" else "Model weights stay on this device after import.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
            )
            Text(
                "Import accepts LiteRT-LM .litertlm files only. GGUF/GGML, ONNX and raw TFLite models need a different inference backend. Aura copies the selected file into app-private storage; the original remains in its source folder, so allow enough free space for one extra copy.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { modelPicker.launch(arrayOf("*/*")) },
                    enabled = !state.isThinking && !state.isLoadingModel && !state.isImportingModel,
                    colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                ) {
                    if (state.isImportingModel) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    else Text("IMPORT .LITERTLM", fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
                if (state.selectedModelIsCustom) {
                    TextButton(onClick = onUseBuiltInModel, enabled = !state.isThinking && !state.isImportingModel) {
                        Text("USE QWEN", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    TextButton(onClick = onRemoveCustomModel, enabled = !state.isThinking && !state.isImportingModel) {
                        Text("REMOVE", color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
            }
            if (state.isModelReady) {
                TextButton(onClick = onUnloadModel, enabled = !state.isThinking) {
                    Text("UNLOAD NOW · FREE RAM", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
            }
            state.modelError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp) }
            Text("AUTO-UNLOAD AFTER IDLE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "Keep", 30 to "30 sec", 90 to "90 sec", 300 to "5 min").forEach { (seconds, label) ->
                    FilterChip(
                        selected = state.idleUnloadSeconds == seconds,
                        onClick = { onIdleUnloadSecondsChange(seconds) },
                        label = { Text(label, fontFamily = Manrope, fontSize = 8.sp) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider(color = AuraTokens.Hairline)
            Text("PRELOADED SKILLS", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Text("Built-in guidance is installed locally the first time you open Aura Agent. Skills are reference material, not executable code or permission to bypass confirmations.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            if (state.agentSkills.isEmpty()) Text("Loading built-in and imported skills…", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
            else state.agentSkills.forEach { skill ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(skill.name, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 10.sp)
                        Text(skill.description, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp, lineHeight = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(checked = skill.enabled, onCheckedChange = { onSetSkillEnabled(skill.id, it) })
                }
            }
            state.agentSettingsError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp) }
        }
    }
    if (confirmClearMemory) AlertDialog(
        onDismissRequest = { confirmClearMemory = false },
        title = { Text("Clear saved memory?") },
        text = { Text("This permanently removes all Aura memory notes from this device. Chat history is not affected.") },
        confirmButton = { TextButton(onClick = { onClearMemories(); confirmClearMemory = false }) { Text("CLEAR MEMORY") } },
        dismissButton = { TextButton(onClick = { confirmClearMemory = false }) { Text("CANCEL") } },
    )
}
