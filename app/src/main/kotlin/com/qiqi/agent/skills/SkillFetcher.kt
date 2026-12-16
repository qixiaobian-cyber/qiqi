package com.qiqi.agent.skills

import com.qiqi.agent.skill.GitHubRef
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** 从 GitHub 拉技能包。下载到缓存目录，装完由调用方删掉。 */
class SkillFetcher(private val client: OkHttpClient = defaultClient()) {

    /**
     * 下载仓库整包，返回 zip 文件与实际用到的分支。
     *
     * 用户没在地址里写分支时先试 main 再试 master——两种默认分支都很常见，
     * 让用户先猜哪个是对的没有意义。
     */
    fun download(ref: GitHubRef, cacheDir: File): Result<Pair<File, String>> = runCatching {
        val branches = ref.branch?.let { listOf(it) } ?: listOf("main", "master")
        var lastError: Throwable? = null

        branches.forEach { branch ->
            val attempt = runCatching { fetch(ref, branch, cacheDir) }
            attempt.getOrNull()?.let { return@runCatching it to branch }
            lastError = attempt.exceptionOrNull()
        }
        throw lastError ?: IllegalStateException("下载失败")
    }

    private fun fetch(ref: GitHubRef, branch: String, cacheDir: File): File {
        val request = Request.Builder().url(ref.zipUrl(branch)).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    if (response.code == 404) "仓库或分支不存在（$branch）"
                    else "下载失败：HTTP ${response.code}"
                )
            }
            val body = response.body ?: throw IllegalStateException("下载内容为空")
            cacheDir.mkdirs()
            val file = File(cacheDir, "skill-${System.currentTimeMillis()}.zip")
            body.byteStream().use { input -> file.outputStream().buffered().use { input.copyTo(it) } }
            return file
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        /**
         * GitHub 的 zip 里所有文件都在 `<仓库名>-<分支>/` 下，
         * 子目录技能要把这段前缀一起传给 SkillStore。
         */
        fun pathPrefix(ref: GitHubRef, branch: String): String = buildString {
            append(ref.repo)
            append('-')
            append(branch.replace('/', '-'))
            val sub = ref.path?.trim('/').orEmpty()
            if (sub.isNotEmpty()) {
                append('/')
                append(sub)
            }
        }
    }
}
