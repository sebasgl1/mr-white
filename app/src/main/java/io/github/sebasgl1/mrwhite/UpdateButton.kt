package io.github.sebasgl1.mrwhite

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

private sealed interface Upd {
    data object Idle : Upd
    data object Checking : Upd
    data object UpToDate : Upd
    data class Available(val info: UpdateInfo) : Upd
    data class Downloading(val progress: Float) : Upd
    data class Ready(val apk: File) : Upd
    data class Failed(val msg: String) : Upd
}

/** "v0.7.0 · Buscar actualización": revisa GitHub, descarga la versión nueva y abre el instalador. */
@Composable
fun UpdateButton(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val updater = remember { Updater(ctx.applicationContext) }
    val scope = rememberCoroutineScope()
    var st by remember { mutableStateOf<Upd>(Upd.Idle) }

    TextButton(
        onClick = {
            st = Upd.Checking
            scope.launch {
                st = runCatching { updater.check() }.fold(
                    onSuccess = { if (it == null) Upd.UpToDate else Upd.Available(it) },
                    onFailure = { Upd.Failed("No se pudo revisar. ¿Hay internet?") },
                )
            }
        },
        modifier = modifier.testTag("update-check"),
    ) {
        Text("v${updater.versionName} · Buscar actualización", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }

    val s = st
    if (s == Upd.Idle) return
    val busy = s == Upd.Checking || s is Upd.Downloading
    OnPaper {
    AlertDialog(
        onDismissRequest = { if (!busy) st = Upd.Idle },
        title = {
            Text(when (s) {
                Upd.Checking -> "Buscando…"
                Upd.UpToDate -> "Estás al día"
                is Upd.Available -> "Versión ${s.info.versionName} disponible"
                is Upd.Downloading -> "Descargando…"
                is Upd.Ready -> "Lista para instalar"
                is Upd.Failed -> "Algo falló"
                Upd.Idle -> ""
            })
        },
        text = {
            Column {
                when (s) {
                    Upd.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    Upd.UpToDate -> Text("Ya tienes la última versión (v${updater.versionName}).")
                    is Upd.Available -> {
                        if (s.info.notes.isNotBlank()) {
                            Text("Novedades:", fontWeight = FontWeight.Bold)
                            Text(s.info.notes, fontSize = 14.sp, modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()))
                            Spacer(Modifier.height(10.dp))
                        }
                        Text("Descarga: %.1f MB".format(s.info.apkSize / 1e6), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is Upd.Downloading -> {
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text("${(s.progress * 100).toInt()} %")
                    }
                    is Upd.Ready -> Text(
                        "Android te pedirá confirmar. Tus jugadores y puntajes se conservan.\n\n" +
                            "La primera vez se abre un ajuste para permitir que Mr. White instale actualizaciones: actívalo, vuelve y toca Instalar otra vez."
                    )
                    is Upd.Failed -> Text(s.msg)
                    Upd.Idle -> {}
                }
            }
        },
        confirmButton = {
            when (s) {
                is Upd.Available -> TextButton(onClick = {
                    st = Upd.Downloading(0f)
                    scope.launch {
                        st = runCatching { updater.prepare(s.info) { p -> st = Upd.Downloading(p) } }.fold(
                            onSuccess = { Upd.Ready(it) },
                            onFailure = { Upd.Failed("No se pudo descargar. Intenta de nuevo.") },
                        )
                    }
                }) { Text("Actualizar") }
                // El permiso se revisa al tocar, no al dibujar: así sirve apenas se vuelve del ajuste
                is Upd.Ready -> TextButton(onClick = {
                    runCatching { if (updater.canInstall()) updater.install(s.apk) else updater.askInstallPermission() }
                        .onFailure { st = Upd.Failed("No se pudo abrir el instalador de Android.") }
                }) { Text("Instalar") }
                Upd.UpToDate, is Upd.Failed -> TextButton(onClick = { st = Upd.Idle }) { Text("Cerrar") }
                else -> {}
            }
        },
        dismissButton = {
            if (s is Upd.Available || s is Upd.Ready) TextButton(onClick = { st = Upd.Idle }) { Text("Ahora no") }
        },
    )
    }
}
