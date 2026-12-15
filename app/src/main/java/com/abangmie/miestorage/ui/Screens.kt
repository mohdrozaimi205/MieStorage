package com.abangmie.miestorage.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abangmie.miestorage.data.AppItem
import com.abangmie.miestorage.data.Cat
import com.abangmie.miestorage.data.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Ground = Color(0xFF111216)
val Card = Color(0xFF17181D)
val Line = Color(0xFF23242B)
val TextMain = Color(0xFFECECF1)
val TextSub = Color(0xFF8C8C99)
val TextSoft = Color(0xFFA3A3B0)

@Composable
fun MieStorageApp(vm: StorageViewModel, hasMediaPermission: Boolean, onAskMedia: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) vm.afterRemove()
    }
    val launchRemove: (Boolean) -> Unit = { all ->
        vm.removeRequest(all)?.let { pi -> launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build()) }
    }
    BackHandler(enabled = s.screen != Screen.MAIN) { vm.back() }

    Box(Modifier.fillMaxSize().background(Ground)) {
        when (s.screen) {
            Screen.MAIN -> MainScreen(s, vm, hasMediaPermission, onAskMedia)
            Screen.DETAIL -> DetailScreen(s, vm, launchRemove)
            Screen.APPS -> AppsScreen(s, vm)
        }
    }
}

@Composable
private fun Dot(color: Color, size: Int = 10) =
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(3.dp)).background(color))

@Composable
private fun BigNumber(bytes: Long, sizeSp: Int = 52) {
    val gb = bytes / 1e9
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            if (gb >= 1) String.format("%.1f", gb) else "${(bytes / 1e6).toInt()}",
            fontSize = sizeSp.sp, fontWeight = FontWeight.Bold, color = TextMain, letterSpacing = (-2).sp,
        )
        Text(
            if (gb >= 1) "GB" else "MB", fontSize = (sizeSp / 2).sp, fontWeight = FontWeight.Bold,
            color = TextMain, modifier = Modifier.padding(start = 4.dp, bottom = (sizeSp / 7).dp),
        )
    }
}

@Composable
private fun MainScreen(s: UiState, vm: StorageViewModel, hasMedia: Boolean, onAskMedia: () -> Unit) {
    val context = LocalContext.current
    val shown = s.sizes.values.sum()
    LaunchedEffect(s.freedNote) { if (s.freedNote != null) { delay(5000); vm.clearNote() } }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("MieStorage", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.scan() }, enabled = !s.scanning) {
                Icon(Icons.Filled.Refresh, contentDescription = "Imbas semula", tint = TextMain)
            }
        }
        Column(Modifier.padding(horizontal = 22.dp, vertical = 14.dp)) {
            Text("Storan telefon", color = TextSub, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                BigNumber(if (s.scanning) shown else s.used)
                Text("daripada ${fmt(s.total)}", color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
            }
            val status = when {
                s.scanning -> "Mengimbas…"
                s.freedNote != null -> "✓ ${s.freedNote}"
                s.scanned -> "✓ Imbasan siap · ${fmt(s.total - s.used)} masih kosong"
                else -> ""
            }
            Text(status, color = if (s.scanning) TextSub else Color(0xFF9FD67A), fontSize = 13.sp)
        }
        Box(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(12.dp),
        ) {
            PixelBar(
                total = s.total, sizes = s.sizes, highlight = null, scanning = s.scanning,
                modifier = Modifier.fillMaxWidth().height(116.dp), onTap = { if (!s.scanning) vm.open(it) },
            )
        }
        Spacer(Modifier.height(16.dp))
        Cat.entries.chunked(2).forEach { pair ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { c ->
                    val known = s.sizes.containsKey(c)
                    val needsAccess = (c == Cat.APPS || c == Cat.CACHE) && !s.usageAccess
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(Card)
                            .clickable(enabled = !s.scanning) { vm.open(c) }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(Color(c.color))
                        Text(c.label, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                        Text(
                            when { needsAccess -> "—"; known -> fmt(s.sizes[c] ?: 0); else -> "…" },
                            color = TextSoft, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Suggestion(s, vm, hasMedia, onAskMedia, onUsage = { openUsageAccess(context) })
    }
}

@Composable
private fun Suggestion(s: UiState, vm: StorageViewModel, hasMedia: Boolean, onAskMedia: () -> Unit, onUsage: () -> Unit) {
    val cache = s.sizes[Cat.CACHE] ?: 0
    val trash = s.sizes[Cat.TRASH] ?: 0
    data class Tip(val title: String, val body: String, val button: String, val color: Color, val bg: Color, val action: () -> Unit)
    val tip = when {
        !hasMedia -> Tip("Benarkan akses media", "Supaya saiz foto, video dan audio boleh dikira.", "Benarkan", Color(0xFF9DB8FF), Color(0xFF161C2B), onAskMedia)
        s.scanning -> null
        !s.usageAccess -> Tip("Lihat saiz app & cache", "Hidupkan MieStorage dalam Akses penggunaan.", "Buka", Color(0xFF9DB8FF), Color(0xFF161C2B), onUsage)
        cache > 200_000_000 -> Tip("Cache app guna ${fmt(cache)}", "App akan bina semula cache bila perlu.", "Lihat app", Color(0xFFFFB98F), Color(0xFF2A1C15)) { vm.openApps() }
        trash > 1_000_000 -> Tip("Trash simpan ${fmt(trash)}", "Fail yang awak dah padam masih guna ruang.", "Lihat", Color(0xFFFF9C9A), Color(0xFF2A1718)) { vm.open(Cat.TRASH) }
        else -> null
    } ?: return
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tip.bg).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tip.title, color = tip.color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(tip.body, color = tip.color.copy(alpha = .75f), fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        Button(
            onClick = tip.action, colors = ButtonDefaults.buttonColors(containerColor = tip.color, contentColor = Color(0xFF14100D)),
            modifier = Modifier.heightIn(min = 44.dp),
        ) { Text(tip.button, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun TopBack(vm: StorageViewModel) {
    Row(Modifier.padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.back() }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = TextMain)
        }
        Text("Storan", color = TextSoft, fontSize = 15.sp)
    }
}

@Composable
private fun DetailScreen(s: UiState, vm: StorageViewModel, launchRemove: (Boolean) -> Unit) {
    val cat = s.detail ?: return
    val size = s.sizes[cat] ?: 0
    val pct = if (s.total > 0) (size * 100 / s.total) else 0
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBack(vm)
        Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(Color(cat.color))
                Text(cat.label, color = Color(cat.color), fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
            }
            BigNumber(size, 48)
            Text("$pct% storan · ${cat.desc}", color = TextSub, fontSize = 13.sp)
        }
        Box(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(10.dp),
        ) {
            PixelBar(s.total, s.sizes, cat, false, Modifier.fillMaxWidth().height(64.dp), onTap = { vm.open(it) })
        }
        if (cat == Cat.SYSTEM) {
            Text(
                "Ruang ini dipakai oleh Android, fail sementara sistem dan data yang tak masuk kategori lain. Lebih selamat dibiarkan.",
                color = TextSoft, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(22.dp),
            )
            return@Column
        }
        Row(Modifier.padding(start = 22.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Fail terbesar", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (s.files.isNotEmpty()) {
                if (cat == Cat.TRASH) {
                    OutlinedButton(onClick = { launchRemove(true) }) { Text("Kosongkan Trash", color = Color(0xFFFF9C9A)) }
                } else {
                    OutlinedButton(onClick = { vm.checkAll() }) { Text("Pilih semua", color = TextMain) }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                s.loadingFiles -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(cat.color))
                s.files.isEmpty() -> Text(
                    if (cat == Cat.TRASH) "Trash kosong." else "Tiada fail yang boleh dilihat.",
                    color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(22.dp),
                )
                else -> LazyColumn(contentPadding = PaddingValues(12.dp)) {
                    items(s.files, key = { it.uri.toString() }) { f ->
                        FileRow(f, f.uri in s.checked, Color(cat.color), vm) { vm.toggle(f.uri) }
                    }
                }
            }
        }
        if (s.checked.isNotEmpty()) {
            val bytes = s.files.filter { it.uri in s.checked }.sumOf { it.size }
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF131418)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${s.checked.size} dipilih", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Bebaskan ${fmt(bytes)}", color = TextSub, fontSize = 12.sp)
                }
                Button(
                    onClick = { launchRemove(false) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA5350), contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (cat == Cat.TRASH) "Padam selamanya" else "Pindah ke Trash", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale("ms", "MY"))

@Composable
private fun FileRow(f: FileItem, checked: Boolean, accent: Color, vm: StorageViewModel, onToggle: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(null, f.uri) {
        if (f.isMedia) value = withContext(Dispatchers.IO) { vm.repo.thumbnail(f.uri)?.asImageBitmap() }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (checked) accent.copy(alpha = .10f) else Color.Transparent)
            .clickable(onClick = onToggle).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = .16f)),
            contentAlignment = Alignment.Center,
        ) {
            val b = thumb
            if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = accent)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(f.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${f.folder.substringAfterLast('/').ifEmpty { "Storan" }} · ${dateFmt.format(Date(f.dateSec * 1000))}",
                color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(fmt(f.size), color = TextSoft, fontSize = 13.sp)
        Checkbox(
            checked = checked, onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = accent, uncheckedColor = TextSub),
        )
    }
}

@Composable
private fun AppsScreen(s: UiState, vm: StorageViewModel) {
    val context = LocalContext.current
    val cache = s.sizes[Cat.CACHE] ?: 0
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBack(vm)
        Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(Color(Cat.CACHE.color))
                Text("Cache app", color = Color(0xFFFFB98F), fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
            }
            BigNumber(cache, 48)
            Text(
                if (s.usageAccess) "Dalam ${s.apps.count { it.cacheBytes > 0 }} app · selamat dikosongkan" else "Perlu akses penggunaan",
                color = TextSub, fontSize = 13.sp,
            )
        }
        Row(
            Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF191A20))
                .border(1.dp, Color(0xFF25262E), RoundedCornerShape(14.dp)).padding(12.dp),
        ) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = Color(0xFF9DB8FF), modifier = Modifier.size(18.dp))
            Text(
                "Android tak benarkan app lain kosongkan cache sekali tekan. Tekan Buka, kemudian Kosongkan cache dalam Settings.",
                color = Color(0xFFB4B4C0), fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 10.dp),
            )
        }
        if (!s.usageAccess) {
            Column(Modifier.padding(22.dp)) {
                Text("Untuk lihat saiz setiap app dan cachenya, hidupkan MieStorage dalam Akses penggunaan.", color = TextSoft, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(14.dp))
                Button(onClick = { openUsageAccess(context) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Beri akses penggunaan")
                }
            }
            return@Column
        }
        val max = (s.apps.firstOrNull()?.cacheBytes ?: 1).coerceAtLeast(1)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            items(s.apps.filter { it.cacheBytes > 0 }, key = { it.pkg }) { a -> AppRow(a, max, vm) }
        }
    }
}

@Composable
private fun AppRow(a: AppItem, max: Long, vm: StorageViewModel) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, a.pkg) {
        value = withContext(Dispatchers.IO) { vm.repo.appIcon(a.pkg)?.asImageBitmap() }
    }
    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF22232A)), contentAlignment = Alignment.Center) {
            val b = icon
            if (b != null) Image(b, contentDescription = null, modifier = Modifier.size(36.dp))
            else Text(a.label.take(1).uppercase(), color = TextMain, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(a.label, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0xFF23242B))) {
                Box(Modifier.fillMaxWidth((a.cacheBytes.toFloat() / max).coerceIn(.02f, 1f)).height(5.dp).background(Color(Cat.CACHE.color)))
            }
        }
        Text(fmt(a.cacheBytes), color = TextSoft, fontSize = 13.sp, modifier = Modifier.width(64.dp), maxLines = 1)
        OutlinedButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }) { Text("Buka", color = TextMain) }
    }
}

fun openUsageAccess(context: android.content.Context) {
    val withPkg = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(withPkg)
    } catch (_: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}
