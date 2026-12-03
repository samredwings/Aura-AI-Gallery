        OutlinedButton(onClick = { addingTo = character }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Add, null); Text("Add from library")
                    }
                }
            }
        }
    }
    if (showCreate) {
        NameDialog("Create character", "Character name", onDismiss = { showCreate = false }) { name ->
            viewModel.createCharacter(name)
            showCreate = false
        }
    }
    editing?.let { character ->
        NameDialog("Rename character", character.name, onDismiss = { editing = null }) { name ->
            viewModel.renameCharacter(character.id, name)
            editing = null
        }
    }
    addingTo?.let { character ->
        AlertDialog(
            onDismissRequest = { addingTo = null },
            title = { Text("Add media to ${character.name}") },
            text = {
                Column(Modifier.height(360.dp).verticalScroll(rememberScrollState())) {
                    val alreadyAdded = members.filter { it.characterId == character.id }.map { it.mediaItemId }.toSet()
                    items.filterNot { it.id in alreadyAdded }.take(250).forEach { media ->
                        TextButton(onClick = {
                            viewModel.addCharacterMember(character.id, media.id)
                            addingTo = null
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(media.displayName ?: "${if (media.isVideo) "Video" else "Image"} #${media.id}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addingTo = null }) { Text("Done") } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it.take(100) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank() && name.trim().length <= 80) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LineagePanel(
    viewModel: GenerationIntelligenceViewModel,
    items: List<MediaItem>,
    relationships: List<MediaRelationshipEntity>,
    provenance: List<GenerationProvenanceEntity>,
    initialRelationshipFilter: String?,
) {
    var metadataItemId by rememberSaveable { mutableStateOf<Long?>(null) }
    var fromId by rememberSaveable { mutableStateOf<Long?>(null) }
    var toId by rememberSaveable { mutableStateOf<Long?>(null) }
    var relationType by rememberSaveable { mutableStateOf("DERIVED_FROM") }
    val pngItems = remember(items) { items.filter { !it.isVideo && it.mimeType == "image/png" } }
    val mediaById = remember(items) { items.associateBy(MediaItem::id) }
    val provenanceByMedia = remember(provenance) { provenance.associateBy(GenerationProvenanceEntity::mediaItemId) }
    var relationshipFilter by remember(initialRelationshipFilter) { mutableStateOf(initialRelationshipFilter) }
    val filteredRelationships = relationships.filter { relation ->
        when (relationshipFilter) {
            null -> true
            "GENERATION_SETS" -> relation.relationshipType in setOf("DERIVED_FROM", "SAME_GENERATION_JOB")
            else -> relation.relationshipType == relationshipFilter
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard(
            "Embedded metadata import",
            "Reads bounded PNG tEXt/iTXt chunks for ComfyUI and Automatic1111. The prompt itself is not saved; only an optional SHA-256 fingerprint is stored. Metadata stays UNVERIFIED until you review it.",
        )
        MediaPicker("PNG image", pngItems, metadataItemId) { metadataItemId = it }
        Button(
            onClick = { pngItems.firstOrNull { it.id == metadataItemId }?.let(viewModel::importPngMetadata) },
            enabled = metadataItemId != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Outlined.Refresh, null); Text("Read embedded metadata") }
        if (pngItems.isEmpty()) Text("No PNG images are currently available in the visible library.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)

        Text("EXPLICIT LINEAGE & RELATIONSHIPS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        InfoCard(
            "Create a link you know is true",
            "Choose the source/earlier asset first and the derived/later asset second. Links created here are user-confirmed, not AI guesses.",
        )
        MediaPicker("Source / earlier item", items, fromId) { fromId = it }
        MediaPicker("Derived / later item", items, toId) { toId = it }
        RelationshipPicker(relationType) { relationType = it }
        Button(
            onClick = {
                val source = items.firstOrNull { it.id == fromId }
                val target = items.firstOrNull { it.id == toId }
                if (source != null && target != null) viewModel.createRelationship(source, target, relationType)
            },
            enabled = fromId != null && toId != null && fromId != toId,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Outlined.Link, null); Text("Save confirmed relationship") }

        Text("SAVED RELATIONSHIPS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        RelationshipPicker(relationshipFilter ?: "ALL", allowAll = true) { relationshipFilter = it.takeUnless { value -> value == "ALL" } }
        if (filteredRelationships.isEmpty()) EmptyRule("No relationships recorded", "Import supported PNG metadata or add a lineage link above. Aura does not invent matches.")
        filteredRelationships.take(100).forEach { relation ->
            val from = mediaById[relation.fromMediaItemId]?.displayName ?: "Media #${relation.fromMediaItemId}"
            val to = mediaById[relation.toMediaItemId]?.displayName ?: "Media #${relation.toMediaItemId}"
            Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(relation.relationshipType.replace('_', ' '), color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text("$from  →  $to", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${relation.evidenceSource} · ${relation.reviewState}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    if (relation.reviewState == "SUGGESTED") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { viewModel.reviewRelationship(relation.id, true) }) { Text("Confirm") }
                            TextButton(onClick = { viewModel.reviewRelationship(relation.id, false) }) { Text("Reject") }
                        }
                    }
                }
            }
        }

        Text("IMPORTED PROVENANCE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        if (provenance.isEmpty()) Text("No generation provenance yet.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        provenance.take(100).forEach { record ->
            val name = mediaById[record.mediaItemId]?.displayName ?: "Media #${record.mediaItemId}"
            Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(name, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${record.providerId ?: record.originKind} · ${record.modelId ?: "model unknown"} · ${record.metadataTrust}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    record.seed?.let { Text("Seed: $it", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    record.parentMediaItemId?.let { parent ->
                        Text("Derived from: ${mediaById[parent]?.displayName ?: "Media #$parent"}", color = AuraTokens.Safelight, fontFamily = Manrope, fontSize = 9.sp)
                    }
                    record.promptHash?.let { Text("Prompt fingerprint: ${it.take(16)}…", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    if (record.metadataTrust == "UNVERIFIED" && record.providerId in setOf("comfyui", "automatic1111")) {
                        TextButton(onClick = { viewModel.confirmEmbeddedMetadata(record.mediaItemId) }) { Text("Trust these imported fields") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPicker(label: String, items: List<MediaItem>, selectedId: Long?, onSelect: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = items.firstOrNull { it.id == selectedId }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: ${selected?.displayName ?: "Choose media"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.take(250).forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.displayName ?: "Media #${item.id}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { onSelect(item.id); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun RelationshipPicker(selected: String, allowAll: Boolean = false, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val types = (if (allowAll) listOf("ALL") else emptyList()) + listOf("DERIVED_FROM", "CONTINUATION_OF", "SAME_GENERATION_JOB", "SAME_CHARACTER", "VISUALLY_SIMILAR", "SAME_SCENE")
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Relationship: ${selected.replace('_', ' ')}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            types.forEach { type -> DropdownMenuItem(text = { Text(type.replace('_', ' ')) }, onClick = { onSelect(type); expanded = false }) }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface2), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(body, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        }
    }
}

@Composable
private fun EmptyRule(title: String, message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(message, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        }
    }
}
