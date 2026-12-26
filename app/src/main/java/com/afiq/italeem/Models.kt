package com.afiq.italeem

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

// All models are tolerant: nearly every field is optional (same approach as the iOS Decodable structs).

/** Moodle sometimes sends true/false and sometimes 1/0. */
object FlexBoolSerializer : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("FlexBool", PrimitiveKind.BOOLEAN)
    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
    override fun deserialize(decoder: Decoder): Boolean {
        val el = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return decoder.decodeBoolean()
        val p = el as? JsonPrimitive ?: return false
        return p.booleanOrNull ?: p.intOrNull?.let { it != 0 } ?: (p.content == "1")
    }
}

@Serializable data class Session(val token: String, val privateToken: String? = null)
@Serializable data class TokenResp(val token: String? = null, val privatetoken: String? = null,
                                   val error: String? = null, val errorcode: String? = null)
@Serializable data class AutoKey(val key: String, val autologinurl: String)

@Serializable data class SiteInfo(
    val userid: Int,
    val fullname: String,
    val userpictureurl: String? = null,
    val sitename: String? = null
)

@Serializable data class CourseList(val courses: List<Course> = emptyList())
@Serializable data class Course(
    val id: Int,
    val fullname: String,
    val shortname: String? = null,
    val progress: Double? = null,
    val isfavourite: Boolean? = null,
    val hidden: Boolean? = null,
    val courseimage: String? = null
)

@Serializable data class CourseSection(
    val id: Int,
    val name: String = "",
    val summary: String? = null,
    val modules: List<Module> = emptyList()
)
@Serializable data class Module(
    val id: Int,
    val name: String,
    val modname: String,
    val instance: Int? = null,
    val url: String? = null,
    val description: String? = null,
    val uservisible: Boolean? = null,
    val contents: List<ModContent>? = null
)
@Serializable data class ModContent(
    val type: String? = null,
    val filename: String? = null,
    val fileurl: String? = null,
    val filesize: Long? = null,
    val timemodified: Long? = null,
    val mimetype: String? = null
) {
    val key: String get() = (fileurl ?: "") + (filename ?: "")
}

@Serializable data class NotifResp(val notifications: List<Notif> = emptyList())
@Serializable data class Notif(
    val id: Int,
    val subject: String? = null,
    val smallmessage: String? = null,
    val timecreated: Long? = null,
    val read: Boolean? = null,
    val contexturl: String? = null,
    val component: String? = null,
    val eventtype: String? = null,
    val fullmessage: String? = null,
    val fullmessagehtml: String? = null,
    val text: String? = null,
    val customdata: kotlinx.serialization.json.JsonElement? = null   // forum alerts carry the discussion id here
)

@Serializable data class DiscResp(val discussions: List<Discussion> = emptyList())
@Serializable data class Discussion(
    val id: Int,
    val discussion: Int,
    val name: String? = null,
    val subject: String? = null,
    val message: String? = null,
    val userfullname: String? = null,
    val created: Long? = null,
    val numreplies: Int? = null
)
@Serializable data class PostsResp(val posts: List<Post> = emptyList())
@Serializable data class Post(
    val id: Int,
    val subject: String? = null,
    val message: String? = null,
    val timecreated: Long? = null,
    val author: PAuthor? = null
)
@Serializable data class PAuthor(val fullname: String? = null)

@Serializable data class GradesResp(val usergrades: List<UserGrade> = emptyList())
@Serializable data class UserGrade(val gradeitems: List<GradeItem> = emptyList())
@Serializable data class GradeItem(
    val id: Int,
    val itemname: String? = null,
    val gradeformatted: String? = null,
    val rangeformatted: String? = null,
    val percentageformatted: String? = null
)

@Serializable data class Person(
    val id: Int, val fullname: String, val profileimageurlsmall: String? = null,
    val profileimageurl: String? = null,
    val groups: List<UPGroup>? = null,      // the course groups the participant is in (Groups tab)
    val roles: List<UPRole>? = null         // course roles (course page header: lecturers)
)

@Serializable data class AssignResp(val courses: List<AssignCourse> = emptyList())
@Serializable data class AssignCourse(val id: Int, val assignments: List<Assign> = emptyList())
@Serializable data class AssignCfg(
    val subtype: String? = null, val plugin: String? = null,
    val name: String? = null, val value: String? = null
)
@Serializable data class Assign(
    val id: Int,
    val cmid: Int,
    val name: String,
    val duedate: Long? = null,
    val intro: String? = null,
    val submissiondrafts: Int? = null,
    val configs: List<AssignCfg>? = null,
    val introattachments: List<IntroFile>? = null
) {
    fun cfg(plugin: String, name: String): String? =
        configs?.firstOrNull { it.subtype == "assignsubmission" && it.plugin == plugin && it.name == name }?.value
    fun enabled(plugin: String) = cfg(plugin, "enabled") == "1"
}

/** A file the lecturer attached to the assignment description */
@Serializable data class IntroFile(
    val filename: String? = null,
    val fileurl: String? = null,
    val filesize: Long? = null,
    val timemodified: Long? = null
) {
    val key: String get() = fileurl ?: filename ?: "file"
}

@Serializable data class StatusResp(val lastattempt: LastAttempt? = null, val feedback: Feedback? = null)
@Serializable data class LastAttempt(
    val submission: Sub? = null,
    val gradingstatus: String? = null,
    @Serializable(with = FlexBoolSerializer::class) val canedit: Boolean? = null,
    @Serializable(with = FlexBoolSerializer::class) val cansubmit: Boolean? = null,
    @Serializable(with = FlexBoolSerializer::class) val locked: Boolean? = null
)
@Serializable data class Sub(val status: String? = null, val timemodified: Long? = null, val plugins: List<SubPlugin>? = null)
@Serializable data class SubPlugin(
    val type: String? = null,
    val fileareas: List<FileArea>? = null,
    val editorfields: List<EditorField>? = null
)
@Serializable data class FileArea(val area: String? = null, val files: List<FileRef>? = null)
@Serializable data class FileRef(val filename: String? = null, val fileurl: String? = null, val timemodified: Long? = null) {
    val key: String get() = (fileurl ?: "") + (filename ?: "")
}
@Serializable data class EditorField(val name: String? = null, val text: String? = null)
@Serializable data class FeedbackGrade(val grader: Int? = null, val timemodified: Long? = null)
@Serializable data class Feedback(
    val gradefordisplay: String? = null,
    val gradeddate: Long? = null,
    val grade: FeedbackGrade? = null,
    val plugins: List<SubPlugin>? = null
)

// Messaging
@Serializable data class ChatConvResp(val conversations: List<ChatConv> = emptyList())
@Serializable data class ChatConv(
    val id: Int,
    val name: String? = null,
    val subname: String? = null,
    val imageurl: String? = null,
    val type: Int? = null,          // 1 = private, 2 = group, 3 = self
    val membercount: Int? = null,
    val unreadcount: Int? = null,
    val members: List<ChatMember>? = null,
    val messages: List<ChatMsg>? = null
) {
    val title: String get() = name?.takeIf { it.isNotEmpty() } ?: members?.firstOrNull()?.fullname ?: "Conversation"
    val unread: Int get() = unreadcount ?: 0
    val avatarURL: String? get() = imageurl ?: members?.firstOrNull()?.profileimageurlsmall
}
@Serializable data class ChatMember(val id: Int, val fullname: String? = null, val profileimageurlsmall: String? = null)
@Serializable data class ChatMsg(
    val id: Int,
    val useridfrom: Int? = null,
    val text: String? = null,
    val timecreated: Long? = null
)
@Serializable data class ChatThreadResp(val members: List<ChatMember>? = null, val messages: List<ChatMsg>? = null)

// Other people's profiles
@Serializable data class UPField(val name: String? = null, val value: String? = null, val shortname: String? = null)
@Serializable data class UPGroup(val id: Int? = null, val name: String? = null, val description: String? = null)
@Serializable data class UPRole(val roleid: Int? = null, val name: String? = null, val shortname: String? = null)
@Serializable data class UPCourse(val id: Int, val fullname: String? = null, val shortname: String? = null)
@Serializable data class UPBadge(val id: Int, val name: String? = null, val badgeurl: String? = null)
@Serializable data class UPBadges(val badges: List<UPBadge>? = null)
@Serializable data class UserProfileData(
    val id: Int,
    val fullname: String? = null,
    val firstname: String? = null,
    val lastname: String? = null,
    val email: String? = null,
    val department: String? = null,
    val institution: String? = null,
    val city: String? = null,
    val country: String? = null,
    val address: String? = null,
    val phone1: String? = null,
    val phone2: String? = null,
    val interests: String? = null,
    val description: String? = null,
    val firstaccess: Long? = null,
    val lastaccess: Long? = null,
    val profileimageurl: String? = null,
    val customfields: List<UPField>? = null,
    val groups: List<UPGroup>? = null,
    val roles: List<UPRole>? = null,
    val enrolledcourses: List<UPCourse>? = null
)

// Quizzes (shown by QuizScreen; saved for offline use by OfflinePrefetch)
@Serializable data class QuizResp(val quizzes: List<Quiz> = emptyList())
@Serializable data class Quiz(
    val id: Int,
    val coursemodule: Int = 0,
    val name: String = "",
    val intro: String? = null,
    val timeopen: Long? = null,
    val timeclose: Long? = null,
    val timelimit: Long? = null,
    val attempts: Int? = null,
    val grade: Double? = null
)
@Serializable data class QuizAttemptsResp(val attempts: List<QuizAttempt> = emptyList())
@Serializable data class QuizAttempt(
    val id: Int,
    val attempt: Int? = null,
    val state: String? = null,
    val timestart: Long? = null,
    val timefinish: Long? = null,
    val sumgrades: Double? = null
)
