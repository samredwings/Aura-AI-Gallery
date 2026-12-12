rememberSaveable { mutableStateOf<Long?>(null) }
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
    var pickerOpen by remember { mutableStateOf(false) }
    var search by remember(label) { mutableStateOf("") }
    val selected = items.firstOrNull { it.id == selectedId }
    val filteredItems = remember(items, search) {
        val query = search.trim()
        if (query.isBlank()) items
        else items.filter { media ->
            media.displayName.orEmpty().contains(query, ignoreCase = true) ||
                media.bucketName.contains(query, ignoreCase = true) ||
                media.relativePath.contains(query, ignoreCase = true)
        }
    }
    OutlinedButton(onClick = { search = ""; pickerOpen = true }, modifier = Modifier.fillMaxWidth()) {
        Text("$label: ${selected?.displayName ?: "Choose media"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text("Choose $label") },
            text = {
                Column(Modifier.fillMaxWidth().height(390.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it.take(100) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search filename, album or folder") },
                    )
                    Text("${filteredItems.size} matching media items", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    if (filteredItems.isEmpty()) {
                        EmptyRule("No matching media", "Try another filename, album or folder name.")
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(count = filteredItems.size, key = { filteredItems[it].id }) { index ->
                                val media = filteredItems[index]
                                TextButton(
                                    onClick = { onSelect(media.id); pickerOpen = false },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (media.isVideo) Icons.Outlined.Movie else Icons.Outlined.PhotoLibrary,
                                            contentDescription = null,
                                            tint = AuraTokens.Safelight,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            media.displayName ?: "${if (media.isVideo) "Media" else "Image"} #${media.id}",
                                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickerOpen = false }) { Text("CANCEL") } },
        )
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
