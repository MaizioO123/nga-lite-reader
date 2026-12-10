package com.ngalite.reader.data

/** 版块引用（fid 为 NGA 版面 id，可能为负数）。 */
data class ForumRef(
    val fid: Int,
    val name: String,
    val group: String? = null,
)

/** 全部版块里的一个分组，例如“魔兽世界 / 艾泽拉斯议事厅”。 */
data class ForumGroup(
    val name: String,
    val forums: List<ForumRef>,
)

data class ThreadSummary(
    val tid: Long,
    val fid: Int,
    val subject: String,
    val author: String,
    val authorId: Long,
    val replies: Int,
    val postDate: Long,
    val lastPost: Long,
    val lastPoster: String,
    val isLocked: Boolean,
    val hasAttachment: Boolean,
    val recommend: Int,
)

data class ThreadListPage(
    val forumName: String,
    val fid: Int,
    val threads: List<ThreadSummary>,
    val page: Int,
    val totalPages: Int,
    val totalRows: Int,
)

data class PostComment(
    val author: String,
    val content: String,
)

data class Post(
    val pid: Long,
    val tid: Long,
    val floor: Int,
    val authorId: Long,
    val author: String,
    /** 原始 BBCode 正文，渲染前不要做 HTML 反转义以外的处理。 */
    val content: String,
    val postDate: String,
    val score: Int,
    val alterInfo: String?,
    val comments: List<PostComment>,
) {
    val isOp: Boolean get() = floor == 0
}

data class ThreadDetail(
    val tid: Long,
    val fid: Int,
    val subject: String,
    val forumName: String,
    val posts: List<Post>,
    val page: Int,
    val totalPages: Int,
    val totalRows: Int,
    val isLocked: Boolean,
    val attachBase: String,
)

/** NGA 返回的业务错误；loginRequired 表示需要登录（通常是 403 + “未登录”）。 */
open class NgaException(
    message: String,
    val loginRequired: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

class NgaHttpException(val status: Int, val body: String) :
    Exception("HTTP $status: ${body.take(200)}")

/** NGA 偶尔会返回被截断/不完整的 JSON，捕获后走 HTML 兜底。 */
class NgaFormatException(cause: Throwable? = null, val raw: String = "") :
    NgaException("数据格式异常", cause = cause)
