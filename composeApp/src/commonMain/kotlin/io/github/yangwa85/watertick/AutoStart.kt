package io.github.yangwa85.watertick

/**
 * 开机自启动能力。只在 jpackage 启动器下开放配置——
 * 便携版的 exe 同样可用，与是否安装到 Program Files 无关；
 * 开发环境跑的是 JVM 路径，写进系统启动项没有意义。
 */
data class AutoStartInfo(
    val supported: Boolean,
    val enabled: Boolean,
    /** 设置页展示用，例如「Windows 登录时自动运行」 */
    val platformLabel: String,
    /** 操作失败时的原因，成功为 null */
    val error: String? = null,
)

expect object AutoStart {
    /** 当前平台能否配置（安装包 + 支持的操作系统） */
    fun isSupported(): Boolean

    /** 是否已开启 */
    fun isEnabled(): Boolean

    /** 平台描述，例如「Windows 登录时」 */
    fun platformLabel(): String

    /** 开启或关闭，返回最新状态 */
    fun setEnabled(enabled: Boolean): AutoStartInfo

    /**
     * 启动时自愈：用户已开启自启动，但记录的路径和当前可执行文件不一致时按当前路径重写。
     *
     * 便携版最需要这个——文件夹被挪走、重命名或解压时多套了一层目录，
     * 启动项仍指向旧路径，开机后什么都不会发生，用户完全看不出原因。
     */
    fun reconcile()
}
