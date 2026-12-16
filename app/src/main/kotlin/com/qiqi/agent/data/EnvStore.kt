package com.qiqi.agent.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 一条用户自定义的环境变量。 */
@Serializable
data class EnvVar(
    val key: String,
    val value: String,
    /** 关掉后保留配置但不注入，方便临时禁用某个变量。 */
    val enabled: Boolean = true,
)

/**
 * 环境变量白名单与校验。
 *
 * 这些变量会注入到 shell 与沙箱，而 shell 工具本身是 SENSITIVE_WRITE、
 * 每次都要用户审批。如果允许随便设 LD_PRELOAD 或 PATH，模型就能借一次
 * 「无害」的 env 配置绕过审批，在后续命令里注入代码。所以这里显式拒绝
 * 能改变加载器行为或命令解析的变量，而不是只做格式校验。
 */
object EnvRules {

    /** 变量名：字母或下划线开头，只含字母数字下划线。 */
    private val NAME = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")

    /**
     * 拒绝注入的变量名（大写比较）。
     *
     * 共同点：它们都能让「跑一条无害命令」变成执行任意代码。
     */
    val DENIED: Set<String> = setOf(
        // 动态链接器：可加载任意 .so 并抢先执行
        "LD_PRELOAD", "LD_LIBRARY_PATH", "LD_AUDIT", "LD_DEBUG",
        // 命令解析：能把 sh 指向别的程序，或改变启动行为
        "PATH", "SHELL", "ENV", "BASH_ENV", "IFS",
        // Android 运行时
        "ANDROID_DATA", "ANDROID_ROOT", "CLASSPATH",
    )

    /** 校验变量名。合法返回 null，否则返回原因。 */
    fun checkName(name: String): String? = when {
        name.isBlank() -> "变量名不能为空"
        !NAME.matches(name) -> "变量名只能包含字母、数字和下划线，且不能以数字开头"
        name.uppercase() in DENIED -> "$name 会影响程序加载或命令解析，出于安全考虑不允许设置"
        else -> null
    }

    /** 校验变量值。值里出现空字节会让 ProcessBuilder 直接抛异常。 */
    fun checkValue(value: String): String? = when {
        value.contains('\u0000') -> "变量值不能包含空字符"
        value.length > 8192 -> "变量值过长（上限 8192 字符）"
        else -> null
    }

    /** 转成 ProcessBuilder 用的 Map，只保留启用的。 */
    fun toMap(vars: List<EnvVar>): Map<String, String> =
        vars.filter { it.enabled && checkName(it.key) == null && checkValue(it.value) == null }
            .associate { it.key to it.value }
}

/** 环境变量的持久化。 */
class EnvStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qiqi_env", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): List<EnvVar> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<EnvVar>>(raw)
        }.getOrElse { emptyList() }
    }

    fun save(vars: List<EnvVar>) {
        prefs.edit()
            .putString(KEY, json.encodeToString(ListSerializer(EnvVar.serializer()), vars))
            .apply()
    }

    private companion object {
        const val KEY = "vars"
    }
}
