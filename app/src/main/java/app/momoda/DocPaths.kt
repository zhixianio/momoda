package app.momoda

import java.io.File

/**
 * 文档路径与外部 Uri 解析的纯逻辑（不依赖 Android，方便 JVM 单测）。
 * 文档目录内的文件用相对 [dir] 的路径作为 key；目录外的外部文件用 `@ext:` + 绝对路径。
 */
object DocPaths {

    const val EXT_PREFIX = "@ext:"

    /** SAF DocumentId 的 authority 白名单：只有系统外部存储和下载 provider 的 ID 才能安全还原成真实路径。 */
    val ALLOWED_AUTHORITIES = setOf(
        "com.android.externalstorage.documents",
        "com.android.providers.downloads.documents",
    )

    /** 文档相对文档目录的路径，例如 `notes/1104/会议.md`；目录外（或目录内但还没归一化）用 `@ext:` + 绝对路径。 */
    fun key(file: File, dir: File): String =
        if (isInside(file, dir)) file.relativeTo(dir).invariantSeparatorsPath else EXT_PREFIX + file.absolutePath

    /** 是否位于文档目录 [dir] 之内。纯字符串分段比较；来自外部的路径要先经过 [normalizeExternal]。 */
    fun isInside(file: File, dir: File): Boolean = file.startsWith(dir)

    fun fileFor(key: String, dir: File): File =
        if (key.startsWith(EXT_PREFIX)) File(key.removePrefix(EXT_PREFIX)) else File(dir, key)

    /**
     * 归一化来自外部的文件路径：
     * - 先 canonical，解析 `/sdcard`、`/storage/self/primary` 这类软链接；
     * - 忽略大小写判断是否在文档目录内（共享存储大小写不敏感，而 [File.startsWith] 区分大小写）；
     * - 命中时返回 [dir] 下磁盘真实大小写的路径，保证 [key] 与 [list] 得到的相对路径一致；
     * - 目录外返回 canonical 路径。
     */
    fun normalizeExternal(file: File, dir: File): File {
        val canon = runCatching { file.canonicalFile }.getOrDefault(file)
        val dirCanon = runCatching { dir.canonicalFile }.getOrDefault(dir)
        val cp = canon.path
        val dp = dirCanon.path
        if (cp.equals(dp, ignoreCase = true)) return dir
        if (!cp.startsWith(dp + File.separator, ignoreCase = true)) return canon
        val rel = cp.substring(dp.length + 1)
        val existing = runCatching {
            dir.walkTopDown().firstOrNull { child ->
                runCatching { child.canonicalPath.equals(cp, ignoreCase = true) }.getOrDefault(false)
            }
        }.getOrNull()
        return existing ?: File(dir, rel)
    }

    /**
     * 把 SAF DocumentId 还原成文件路径（只处理白名单 provider；MediaStore 的 `_data` 查询在调用方）：
     * - `raw:/storage/...`（Downloads provider）本身就是绝对路径；
     * - `primary:相对路径` → 共享存储根 + 相对路径；
     * - `home:相对路径`（华为「文档」分类）→ 共享存储根/Documents + 相对路径；
     * - `卷名:相对路径` → `/storage/卷名/相对路径`。
     * 解析不出或后缀不是 `.md` 返回 null。
     *
     * 注意：本文件是纯 JVM 逻辑，不能引用 Android 的 Environment；
     * 这里的 `"Documents"` 是 SAF `com.android.externalstorage.documents` 的 `home:` 根所对应的
     * 系统公共目录名，必须与 `Environment.DIRECTORY_DOCUMENTS`（值即 "Documents"）保持一致，
     * 也与 `DocStore.publicDir()` 使用的目录基底一致。改目录名时不要漏改这里。
     */
    fun fileFromDocumentId(id: String, sharedRoot: File): File? {
        val path = if (id.startsWith("raw:")) {
            id.removePrefix("raw:")
        } else {
            val colon = id.indexOf(':')
            if (colon <= 0) return null
            val storage = id.substring(0, colon)
            val rel = id.substring(colon + 1)
            val root = when (storage) {
                "primary" -> sharedRoot
                // SAF home: 根 = Environment.getExternalStoragePublicDirectory(DIRECTORY_DOCUMENTS)
                "home" -> File(sharedRoot, "Documents")
                else -> File("/storage", storage)
            }
            File(root, rel).path
        }
        if (!path.endsWith(".md", ignoreCase = true)) return null
        return File(path)
    }
}
