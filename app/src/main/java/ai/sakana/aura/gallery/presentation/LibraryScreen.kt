FAVORITES to "Favorites",
                ).forEach { (value, label) ->
                    LibraryFilterPill(label = label, selected = filter == value, onClick = { onFilter(value) })
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "PINCH TO RESIZE · HOLD TO SELECT",
                    color = AuraTokens.PaperFaint,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                    letterSpacing = 0.7.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { gridColumnCount = (gridColumnCount - 1).coerceAtLeast(GridDensityRules.MIN_COLUMNS) },
                        enabled = gridColumnCount > GridDensityRules.MIN_COLUMNS,
                        modifier = Modifier.size(32.dp),
                    ) { Icon(Icons.Outlined.Remove, "Larger thumbnails", tint = AuraTokens.PaperMuted) }
                    Text(
                        "$gridColumnCount COLUMNS",
                        color = AuraTokens.AuraA,
                        fontFamily = JetBrainsMono,
                        fontSize = 8.sp,
                    )
                    IconButton(
                        onClick = { gridColumnCount = (gridColumnCount + 1).coerceAtMost(GridDensityRules.MAX_COLUMNS) },
                        enabled = gridColumnCount < GridDensityRules.MAX_COLUMNS,
                        modifier = Modifier.size(32.dp),
                    ) { Icon(Icons.Outlined.Add, "More columns", tint = AuraTokens.PaperMuted) }
                }
            }
        }
        if (searchOpen) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                placeholder = { Text("Times, folders, file names…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = AuraTokens.Paper,
                    unfocusedTextColor = AuraTokens.Paper,
                    focusedBorderColor = AuraTokens.Safelight,
                    unfocusedBorderColor = AuraTokens.Hairline,
                    cursorColor = AuraTokens.Safelight,
                ),
            )
        }
        if (access == MediaAccessLevel.PARTIAL) {
            InfoRule(
                title = "Limited media access",
                message = "Aura can only show the photos and videos Android has allowed. You can manage access at any time.",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                action = "MANAGE ACCESS",
                onAction = onRequestAccess,
            )
        }
        when {
            access == MediaAccessLevel.DENIED && items.isEmpty() -> FirstRunLibrary(
                onChooseMedia,
                onRequestAccess,
                accessPermanentlyDenied = accessPermanentlyDenied,
            )
            filtered.isEmpty() && refreshing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("SCANNING DEVICE LIBRARY", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp)
            }
            filtered.isEmpty() -> EmptyGallery(onChooseMedia)
            else -> DateGroupedMediaGrid(
                gridState = gridState,
                items = filtered,
                refreshing = refreshing,
                onRefresh = onRefresh,
                selectedUris = selectedUris,
                onOpen = onOpenViewer,
                onToggleSelected = onToggleSelected,
                columnCount = gridColumnCount,
                onColumnCountChange = { gridColumnCount = it },
            )
        }
        if (selectedUris.isNotEmpty()) {
            val selectedItems = items.filter { it.contentUri in selectedUris }
            Row(
                Modifier.fillMaxWidth().background(AuraTokens.Surface2).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("${selectedItems.size} selected", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onShareSelected(selectedItems) }) { Text("Share") }
                    TextButton(onClick = { onFavoriteSelected(selectedItems) }) { Text("Favorite") }
                    TextButton(onClick = { onDeleteSelected(selectedItems) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun LibraryFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) AuraTokens.Safelight else AuraTokens.Surface2,
        border = if (selected) null else BorderStroke(1.dp, AuraTokens.Hairline),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            color = if (selected) AuraTokens.InkOnAccent else AuraTokens.PaperMuted,
            fontFamily = Manrope,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
internal fun DateGroupedMediaGrid(
    items: List<MediaItem>,
    selectedUris: Set<String> = emptySet(),
    onOpen: (MediaItem) -> Unit,
    onToggleSelected: (MediaItem) -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    columnCount: Int = DEFAULT_GRID_COLUMNS,
    onColumnCountChange: (Int) -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val latestColumnCount by rememberUpdatedState(columnCount)
    val latestOnColumnCountChange by rememberUpdatedState(onColumnCountChange)
    var pinchAccumulatedScale by remember { mutableFloatStateOf(1f) }
    val pinchZoomState = rememberTransformableState { _, zoomChange, _, _ ->
        pinchAccumulatedScale *= zoomChange
        val next = GridDensityRules.adjustForPinch(latestColumnCount, pinchAccumulatedScale)
        if (next != latestColumnCount) {
            latestOnColumnCountChange(next)
            pinchAccumulatedScale = 1f
        }
    }
    LaunchedEffect(pinchZoomState.isTransformInProgress) {
        if (!pinchZoomState.isTransformInProgress) pinchAccumulatedScale = 1f
    }
    val context = LocalContext.current
    val window = remember(context) { context.findActivityWindow() }
    val pullDistance = remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val refreshThreshold = with(density) { 72.dp.toPx() }
    val maxPullDistance = with(density) { 160.dp.toPx() }
    val pullConnection = remember(refreshing, onRefresh, refreshThreshold, maxPullDistance) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!refreshing && gridState.firstVisibleItemIndex == 0 &&
                    gridState.firstVisibleItemScrollOffset == 0 &&
                    source == NestedScrollSource.UserInput && available.y > 0f
                ) {
                    pullDistance.floatValue = (pullDistance.floatValue + available.y).coerceIn(0f, maxPullDistance)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val shouldRefresh = !refreshing && pullDistance.floatValue >= refreshThreshold
                pullDistance.floatValue = 0f
                if (shouldRefresh) onRefresh()
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(refreshing) {
        if (refreshing) pullDistance.floatValue = 0f
    }
    LaunchedEffect(gridState.isScrollInProgress, window) {
        val activeWindow = window ?: return@LaunchedEffect
        if (gridState.isScrollInProgress) PerformanceMetrics.startScrollFrameMonitor(activeWindow, items.size)
        else PerformanceMetrics.stopScrollFrameMonitor(activeWindow)
    }
    DisposableEffect(window) {
        onDispose { window?.let(PerformanceMetrics::stopScrollFrameMonitor) }
    }
    val groups = remember(items) { groupMediaByDate(items) }
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(GridDensityRules.clampColumns(columnCount)),
        modifier = Modifier.fillMaxSize()
            .background(AuraTokens.Hairline)
            .nestedScroll(pullConnection)
            .transformable(
                state = pinchZoomState,
                lockRotationOnZoomPan = true,
                canPan = { false },
            ),
        contentPadding = PaddingValues(bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        groups.forEach { group ->
            item(
                key = "date-${group.date}",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "date-header",
            ) {
                Row(
                    Modifier.fillMaxWidth().background(AuraTokens.Void).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(dateHeading(group.date), color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(group.items.size.toString(), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp)
                }
            }
            items(
                items = group.items,
                key = { it.contentUri },
                contentType = { "media-tile" },
            ) { item ->
                MediaGridTile(
                    item = item,
                    selected = item.contentUri in selectedUris,
                    onClick = { if (selectedUris.isNotEmpty()) onToggleSelected(item) else onOpen(item) },
                    onLongClick = { onToggleSelected(item) },
                )
            }
        }
    }
    if (refreshing) {
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                .background(AuraTokens.Surface2, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = AuraTokens.Safelight,
                )
                Text("REFRESHING LIBRARY", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }
        }
    }
    }
}

internal fun dateHeading(date: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }
}

private tailrec fun Context.findActivityWindow(): android.view.Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.findActivityWindow()
    else -> null
}
