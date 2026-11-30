package com.proxyandroid.panel

import android.content.Context
import android.content.SharedPreferences
import rikka.shizuku.Shizuku

internal const val FREE_FIRE_MAX_PKG = "com.dts.freefiremax"

// Um ajuste do tipo "settings put <ns> <chave> <valor>"
// padrao = valor usado ao desativar, caso o app não tenha o valor original guardado
internal class Ajuste(val ns: String, val chave: String, val valor: String, val padrao: String)

// Uma função do app (Desempenho, Zero delay, Bateria)
internal class Modulo(
    val id: String,
    val titulo: String,
    val desc: String,
    val ajustes: List<Ajuste>,
    val extrasLigar: (Context) -> List<String> = { emptyList() },
    val extrasDesligar: (Context) -> List<String> = { emptyList() }
)

internal class Resultado(val ok: Boolean, val mensagem: String)

internal object Modulos {

    private fun jogosInstalados(ctx: Context): List<String> =
        listOf(FREE_FIRE_PKG, FREE_FIRE_MAX_PKG).filter {
            try {
                ctx.packageManager.getPackageInfo(it, 0)
                true
            } catch (e: Exception) {
                false
            }
        }

    // 1) Desempenho / jogos (Free Fire)
    val desempenho = Modulo(
        id = "desempenho",
        titulo = "Desempenho para jogos",
        desc = "Animações em 0, GPU/renderização, modo desempenho do Free Fire e limpa apps em segundo plano",
        ajustes = listOf(
            Ajuste("global", "window_animation_scale", "0", "1"),
            Ajuste("global", "transition_animation_scale", "0", "1"),
            Ajuste("global", "animator_duration_scale", "0", "1")
        ),
        extrasLigar = { ctx ->
            val l = mutableListOf("setprop debug.hwui.renderer skiagl")
            jogosInstalados(ctx).forEach { l += "cmd game set --mode performance $it" }
            l += "am kill-all"
            l
        },
        extrasDesligar = { ctx ->
            val l = mutableListOf("setprop debug.hwui.renderer ''")
            jogosInstalados(ctx).forEach { l += "cmd game reset $it" }
            l
        }
    )

    // 2) Zero delay (toque, cursor e pressionar)
    val delay = Modulo(
        id = "delay",
        titulo = "Zero delay (toque e cursor)",
        desc = "Cursor rápido, toque longo mais curto e resposta de toque mais ágil",
        ajustes = listOf(
            Ajuste("system", "pointer_speed", "5", "3"),
            Ajuste("secure", "long_press_timeout", "250", "400"),
            Ajuste("secure", "multi_press_timeout", "250", "300")
        )
    )

    // 3) Bateria (menos gasto com o celular parado)
    val bateria = Modulo(
        id = "bateria",
        titulo = "Economia de bateria",
        desc = "Corta buscas de Wi-Fi/Bluetooth em segundo plano e restringe o Google Play Services no modo soneca",
        ajustes = listOf(
            Ajuste("global", "wifi_scan_always_enabled", "0", "1"),
            Ajuste("global", "ble_scan_always_enabled", "0", "1"),
            Ajuste("global", "adaptive_battery_management_enabled", "1", "1")
        ),
        extrasLigar = { listOf("cmd deviceidle whitelist -com.google.android.gms") },
        extrasDesligar = { listOf("cmd deviceidle whitelist +com.google.android.gms") }
    )

    val todos: List<Modulo> = listOf(desempenho, delay, bateria)
}

// Executa comandos de shell pelo Shizuku
internal object ShizukuShell {

    class Saida(val codigo: Int, val texto: String) {
        val falhou: Boolean
            get() = codigo != 0 || texto.contains("Exception", true) || texto.contains("Error", true)
    }

    // Shizuku.newProcess é privado a partir da API 13.1, então chamamos por reflexão
    private val metodoNewProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
    }

    // Chamar fora da thread principal
    fun rodar(comando: String): Saida {
        return try {
            val proc = metodoNewProcess.invoke(null, arrayOf("sh", "-c", comando), null, null) as Process
            val saida = proc.inputStream.bufferedReader().readText()
            val erro = proc.errorStream.bufferedReader().readText()
            val codigo = proc.waitFor()
            Saida(codigo, (saida + erro).trim())
        } catch (e: Throwable) {
            val causa = e.cause ?: e
            Saida(-1, "Exception: ${causa.message ?: causa.javaClass.simpleName}")
        }
    }
}

// Liga/desliga as funções e guarda os valores originais para restaurar depois
internal object Otimizador {

    private fun chaveOriginal(a: Ajuste) = "orig_${a.ns}_${a.chave}"

    fun ativo(prefs: SharedPreferences, m: Modulo) = prefs.getBoolean("ativo_${m.id}", false)

    private fun mesmoValor(a: String, b: String): Boolean {
        val x = a.toFloatOrNull()
        val y = b.toFloatOrNull()
        return if (x != null && y != null) x == y else a == b
    }

    fun ligar(ctx: Context, prefs: SharedPreferences, m: Modulo): Resultado {
        // Guarda os valores originais só se a função ainda não estava ativa
        if (!ativo(prefs, m)) {
            val ed = prefs.edit()
            for (a in m.ajustes) {
                val atual = ShizukuShell.rodar("settings get ${a.ns} ${a.chave}")
                if (atual.codigo == 0) ed.putString(chaveOriginal(a), atual.texto.trim())
            }
            ed.commit()
        }

        val falhas = mutableListOf<String>()
        for (a in m.ajustes) {
            val r = ShizukuShell.rodar("settings put ${a.ns} ${a.chave} ${a.valor}")
            if (r.falhou) falhas += "${a.chave}: ${r.texto.lineSequence().firstOrNull() ?: "erro"}"
        }
        val avisos = mutableListOf<String>()
        for (c in m.extrasLigar(ctx)) {
            val r = ShizukuShell.rodar(c)
            if (r.falhou) avisos += c
        }

        return finalizar(prefs, m, true, falhas, avisos)
    }

    fun desligar(ctx: Context, prefs: SharedPreferences, m: Modulo): Resultado {
        val falhas = mutableListOf<String>()
        val ed = prefs.edit()
        for (a in m.ajustes) {
            val orig = prefs.getString(chaveOriginal(a), null)
            // Se o original não existe, é "null" ou já era o valor otimizado, usa o padrão
            val destino =
                if (orig == null || orig == "null" || orig.isEmpty() || mesmoValor(orig, a.valor)) a.padrao
                else orig
            val r = ShizukuShell.rodar("settings put ${a.ns} ${a.chave} $destino")
            if (r.falhou) falhas += "${a.chave}: ${r.texto.lineSequence().firstOrNull() ?: "erro"}"
            ed.remove(chaveOriginal(a))
        }
        ed.commit()

        val avisos = mutableListOf<String>()
        for (c in m.extrasDesligar(ctx)) {
            val r = ShizukuShell.rodar(c)
            if (r.falhou) avisos += c
        }

        return finalizar(prefs, m, false, falhas, avisos)
    }

    private fun finalizar(
        prefs: SharedPreferences,
        m: Modulo,
        ligou: Boolean,
        falhas: List<String>,
        avisos: List<String>
    ): Resultado {
        val acao = if (ligou) "ativado" else "desativado"
        return if (falhas.size == m.ajustes.size && m.ajustes.isNotEmpty()) {
            // nada foi aplicado
            prefs.edit().putBoolean("ativo_${m.id}", !ligou).commit()
            Resultado(false, "${m.titulo}: não foi possível aplicar.\n${falhas.joinToString("\n")}")
        } else {
            prefs.edit().putBoolean("ativo_${m.id}", ligou).commit()
            val extra = buildString {
                if (falhas.isNotEmpty()) append("\nAlguns ajustes falharam: ${falhas.joinToString(", ")}")
                if (avisos.isNotEmpty()) append("\nIgnorado neste aparelho: ${avisos.size} comando(s) opcional(is)")
            }
            Resultado(true, "${m.titulo} $acao.$extra")
        }
    }
}
