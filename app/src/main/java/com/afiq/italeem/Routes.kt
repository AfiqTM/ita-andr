package com.afiq.italeem

import kotlinx.serialization.Serializable

// Type-safe navigation routes (primitives only, so they survive process death).
typealias Go = (Any) -> Unit

@Serializable object MainRoute
@Serializable data class CourseRoute(val id: Int, val title: String)
@Serializable data class WebRoute(val url: String, val title: String)
@Serializable data class FileRoute(val url: String, val title: String)
@Serializable data class PageRoute(val courseId: Int, val cmid: Int, val name: String)
@Serializable data class FolderRoute(val courseId: Int, val cmid: Int, val title: String)
@Serializable data class ForumRoute(val forumId: Int, val title: String)
@Serializable data class PostsRoute(val discussionId: Int, val title: String)
@Serializable data class AssignmentRoute(val courseId: Int, val cmid: Int, val name: String, val url: String)
@Serializable data class AttendanceRoute(val cmid: Int, val courseId: Int, val name: String, val url: String)
@Serializable data class UserProfileRoute(val userid: Int, val courseId: Int, val name: String, val imageUrl: String? = null)
@Serializable data class PhotoRoute(val name: String, val url1: String? = null, val url2: String? = null)
@Serializable object ChatsRoute
@Serializable data class ChatThreadRoute(val convId: Int, val toUser: Int, val title: String, val type: Int)
@Serializable data class ChatOpenRoute(val userid: Int, val name: String, val imageUrl: String? = null)
@Serializable object TodoRoute
@Serializable object CalcRoute
@Serializable object ThemesRoute
@Serializable object DriveRoute
@Serializable data class DriveFolderRoute(val id: String, val name: String)
@Serializable data class DriveFileRoute(val id: String, val name: String, val mimeType: String)
@Serializable data class QuizRoute(val courseId: Int, val cmid: Int, val name: String, val url: String)
@Serializable object OfflineRoute
@Serializable object AutoAttendanceRoute
@Serializable object SemesterResourcesRoute
@Serializable object StudyPlanRoute
@Serializable data class PdfRoute(val asset: String, val title: String)
/** A course's group activity (Moodle groups), opened from the course's Groups tab */
@Serializable data class GroupRoute(val courseId: Int, val groupId: Int, val name: String)
/** An alert (usually an announcement) shown from its own text, inside the app */
@Serializable data class AlertRoute(val title: String, val body: String, val time: Long, val url: String)
@Serializable object IMaluumLinkRoute
@Serializable object IMaluumTimetableRoute
@Serializable object IMaluumCAMRoute
@Serializable object IMaluumFinalExamRoute
@Serializable object IMaluumResultRoute
@Serializable object IMaluumMahallahRoute
@Serializable object IMaluumFinanceRoute
@Serializable object PreferencesRoute
