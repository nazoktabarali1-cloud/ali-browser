package com.ali.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Unified AMOLED Glassmorphic design tokens for Ali Browser Android.
 */
object AliProTheme {
    val Black = Color(0xFF000000)
    val Obsidian = Color(0xFF070A0F)
    val GlassBase = Color(0xFF0D131D)
    val GlassElevated = Color(0xFF131B28)
    val GlassBorder = Color(0x1FFFFFFF)       // 12% white specular edge
    val GlassBorderStrong = Color(0x3800E5FF) // subtle cyan rim

    val Cyan = Color(0xFF00E5FF)
    val CyanSoft = Color(0x2600E5FF)
    val Violet = Color(0xFF9D7BFF)
    val Emerald = Color(0xFF00E676)
    val Amber = Color(0xFFFFB300)

    val TextPrimary = Color(0xFFF3F6FA)
    val TextSecondary = Color(0xFF8C97A8)
    val TextMuted = Color(0xFF566070)

    fun ambientBackgroundBrush(isIncognito: Boolean): Brush {
        val glow = if (isIncognito) Color(0x1F9D7BFF) else Color(0x1C00E5FF)
        return Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to glow,
                0.28f to Obsidian,
                0.65f to Black,
                1.0f to Black
            )
        )
    }

    val cyanAccentBrush = Brush.horizontalGradient(
        colors = listOf(Color(0xFF00E5FF), Color(0xFF2979FF))
    )
}

@Composable
fun AliGlassContainer(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val borderColor = if (highlighted) AliProTheme.GlassBorderStrong else AliProTheme.GlassBorder
    val bgColor = if (highlighted) AliProTheme.GlassElevated else AliProTheme.GlassBase
    val clickableMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), shape)
            .then(clickableMod),
        content = content
    )
}

@Composable
fun AliGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = AliProTheme.TextPrimary,
    size: Dp = 40.dp,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    AliGlassContainer(
        modifier = Modifier.size(size),
        shape = CircleShape,
        highlighted = highlighted,
        onClick = onClick
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(20.dp)
                .align(Alignment.Center)
        )
    }
}

@Composable
fun AliGlowingProgressBar(
    progress: Int,
    modifier: Modifier = Modifier
) {
    if (progress !in 1..99) return
    val animated by animateFloatAsState(
        targetValue = (progress / 100f).coerceIn(0.05f, 1f),
        label = "ali_progress"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(animated)
                .clip(RoundedCornerShape(2.dp))
                .background(AliProTheme.cyanAccentBrush)
        )
    }
}

private data class ProSpeedDial(
    val title: String,
    val subtitle: String,
    val url: String,
    val icon: ImageVector,
    val accent: Color
)

/**
 * Flagship AMOLED Glass New Tab / Start Page.
 */
@Composable
fun AliProStartPage(
    isPersian: Boolean,
    isIncognito: Boolean,
    onSearchTap: () -> Unit,
    onVoiceTap: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenIncognito: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenSnapshots: () -> Unit,
    onOpenToolsHub: () -> Unit
) {
    val accent = if (isIncognito) AliProTheme.Violet else AliProTheme.Cyan
    val dials = remember {
        listOf(
            ProSpeedDial("Google", "جستجو", "https://www.google.com", Icons.Default.Search, Color(0xFF4285F4)),
            ProSpeedDial("GitHub", "کد و پروژه", "https://github.com", Icons.Default.Code, Color(0xFFE6EDF3)),
            ProSpeedDial("YouTube", "ویدیو", "https://www.youtube.com", Icons.Default.PlayArrow, Color(0xFFFF4E45)),
            ProSpeedDial("Wikipedia", "دانشنامه", "https://fa.wikipedia.org", Icons.Default.MenuBook, Color(0xFF00E5FF)),
            ProSpeedDial("Translate", "مترجم", "https://translate.google.com", Icons.Default.Translate, Color(0xFF00E676)),
            ProSpeedDial("ChatGPT", "هوش مصنوعی", "https://chatgpt.com", Icons.Default.AutoAwesome, Color(0xFFB388FF)),
            ProSpeedDial("Speedtest", "تست سرعت", "https://fast.com", Icons.Default.Speed, Color(0xFFFFB300)),
            ProSpeedDial("Reddit", "انجمن", "https://www.reddit.com", Icons.Default.Forum, Color(0xFFFF7043))
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AliProTheme.ambientBackgroundBrush(isIncognito))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))

            // Brand emblem pill
            AliGlassContainer(
                shape = CircleShape,
                highlighted = true,
                modifier = Modifier.size(64.dp)
            ) {
                Text(
                    text = "A",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Ali Browser",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = AliProTheme.TextPrimary,
                letterSpacing = (-0.5).sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isIncognito) {
                    if (isPersian) "حالت ناشناس • بدون ذخیره تاریخچه" else "Incognito Mode • No history saved"
                } else {
                    if (isPersian) "سریع • خصوصی • شیشه‌ای AMOLED" else "Fast • Private • AMOLED Glass"
                },
                fontSize = 12.sp,
                color = AliProTheme.TextSecondary
            )

            Spacer(Modifier.height(26.dp))

            // Frosted pill search bar
            AliGlassContainer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(27.dp),
                highlighted = true,
                onClick = onSearchTap
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (isPersian) "جستجو یا تایپ آدرس سایت..." else "Search or type web address...",
                        color = AliProTheme.TextSecondary,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onVoiceTap,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice search",
                            tint = AliProTheme.TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Quick Action Pills Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    label = if (isPersian) "ناشناس" else "Incognito",
                    icon = Icons.Default.VisibilityOff,
                    tint = AliProTheme.Violet,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenIncognito
                )
                QuickActionPill(
                    label = if (isPersian) "بوکمارک" else "Bookmarks",
                    icon = Icons.Default.Bookmark,
                    tint = AliProTheme.Cyan,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenBookmarks
                )
                QuickActionPill(
                    label = if (isPersian) "نشست‌ها" else "Sessions",
                    icon = Icons.Default.Restore,
                    tint = AliProTheme.Amber,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSnapshots
                )
                QuickActionPill(
                    label = if (isPersian) "ابزارها" else "Tools",
                    icon = Icons.Default.Apps,
                    tint = AliProTheme.Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenToolsHub
                )
            }

            Spacer(Modifier.height(26.dp))

            // Section Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPersian) "دسترسی سریع" else "Quick Access",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AliProTheme.TextSecondary
                )
                Text(
                    text = "v1.3 Pro",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent
                )
            }

            Spacer(Modifier.height(12.dp))

            // 4-column Speed Dial Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(dials, key = { it.url }) { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenUrl(item.url) }
                            .padding(vertical = 4.dp)
                    ) {
                        AliGlassContainer(
                            modifier = Modifier.size(54.dp),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title,
                                tint = item.accent,
                                modifier = Modifier
                                    .size(24.dp)
                                    .align(Alignment.Center)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = item.title,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = AliProTheme.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Polished Tools Hub Banner Card
            AliGlassContainer(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                highlighted = true,
                onClick = onOpenToolsHub
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AliProTheme.CyanSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = AliProTheme.Cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "مرکز ابزارهای حرفه‌ای" else "Pro Tools Hub",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AliProTheme.TextPrimary
                        )
                        Text(
                            text = if (isPersian) "امنیت SSL، شبکه، مبدل‌ها و مدیریت هوشمند" else "SSL, Network, Converters & Smart Suite",
                            fontSize = 11.sp,
                            color = AliProTheme.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = null,
                        tint = AliProTheme.Cyan
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    AliGlassContainer(
        modifier = modifier.height(62.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = AliProTheme.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Floating thumb-friendly bottom glass address bar (Chrome/Arc/Safari style).
 */
@Composable
fun AliProFloatingBottomBar(
    displayHost: String,
    isSecure: Boolean,
    isIncognito: Boolean,
    tabCount: Int,
    progress: Int,
    onUrlTap: () -> Unit,
    onReload: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val accent = if (isIncognito) AliProTheme.Violet else AliProTheme.Cyan

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        AliGlassContainer(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(27.dp),
            highlighted = true
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                AliGlowingProgressBar(progress = progress)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onReload, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload",
                            tint = AliProTheme.TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Center URL pill
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(0.76f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .clickable(onClick = onUrlTap)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isSecure) Icons.Default.Lock else Icons.Default.Search,
                            contentDescription = null,
                            tint = if (isSecure) AliProTheme.Emerald else accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = displayHost.ifBlank { "Ali Browser" },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = AliProTheme.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tab counter badge
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(BorderStroke(1.5.dp, accent), RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenTabs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$tabCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }

                    IconButton(onClick = onOpenMenu, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Menu",
                            tint = AliProTheme.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
