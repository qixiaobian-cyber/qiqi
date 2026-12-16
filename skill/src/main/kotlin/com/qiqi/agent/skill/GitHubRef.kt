package com.qiqi.agent.skill

/**
 * GitHub 上的技能来源。
 *
 * 支持用户直接粘贴仓库地址，也支持浏览器地址栏里的子目录地址
 * （`/tree/<分支>/<路径>`），这样从仓库里挑单个技能装时不用手改链接。
 */
data class GitHubRef(
    val owner: String,
    val repo: String,
    /** 指定分支；为空表示由下载方依次试 main 与 master。 */
    val branch: String?,
    /** 仓库内子目录，为空表示整个仓库。 */
    val path: String?,
) {
    /** 下载整包用。codeload 不重定向，比 archive 地址稳。 */
    fun zipUrl(branch: String): String =
        "https://codeload.github.com/$owner/$repo/zip/refs/heads/$branch"

    fun describe(): String = buildString {
        append("$owner/$repo")
        if (!branch.isNullOrBlank()) append("@$branch")
        if (!path.isNullOrBlank()) append("/$path")
    }

    companion object {
        private val HOSTS = setOf("github.com", "www.github.com")

        /**
         * 解析失败返回 null，由调用方提示格式。
         *
         * 只接受 github.com：其它站点（GitLab、Gitee）打包路径各不相同，
         * 与其猜，不如让用户直接装 ZIP。
         */
        fun parse(raw: String): GitHubRef? {
            val raw0 = raw.trim()
            if (raw0.isEmpty()) return null
            val afterScheme = raw0.substringAfter("://", raw0)

            // 第一段带点说明是域名：不是 github 的地址一律不认，否则会把
            // gitlab.com/owner 错当成 owner=gitlab.com、repo=owner
            val host = afterScheme.substringBefore('/')
            var text = when {
                HOSTS.contains(host) -> afterScheme.substringAfter('/')
                host.contains('.') -> return null
                else -> afterScheme
            }
            text = text.trim('/').removeSuffix(".git")
            val parts = text.split('/').filter { it.isNotEmpty() }
            if (parts.size < 2) return null
            val owner = parts[0]
            val repo = parts[1]
            if (owner.isEmpty() || repo.isEmpty()) return null

            // owner/repo 之后就只剩 tree|blob/<分支>/<路径>
            if (parts.size < 4 || (parts[2] != "tree" && parts[2] != "blob")) {
                return GitHubRef(owner, repo, branch = null, path = null)
            }
            val branch = parts[3]
            val path = parts.drop(4).joinToString("/").ifBlank { null }
            return GitHubRef(owner, repo, branch = branch, path = path)
        }
    }
}
