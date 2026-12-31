package com.afiq.italeem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * Official Ionicons v8.1.1 (https://ionic.io/ionicons) rendered as Compose ImageVectors.
 * Generated from official Ionicons SVGs.
 */
object Ionicons {
    private val Black = SolidColor(Color.Black)
    private fun parse(d: String) = PathParser().parsePathString(d).toNodes()
    private inline fun icon(
        name: String,
        vw: Float = 512f,
        vh: Float = 512f,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = vw,
        viewportHeight = vh
    ).apply(block).build()

    object Filled {
        val AccountCircle: ImageVector by lazy {
            icon("person-circle", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.31 48 48 141.31 48 256s93.31 208 208 208 208-93.31 208-208S370.69 48 256 48m-50.22 116.82C218.45 151.39 236.28 144 256 144s37.39 7.44 50.11 20.94c12.89 13.68 19.16 32.06 17.68 51.82C320.83 256 290.43 288 256 288s-64.89-32-67.79-71.25c-1.47-19.92 4.79-38.36 17.57-51.93M256 432a175.5 175.5 0 0 1-126-53.22 122.9 122.9 0 0 1 35.14-33.44C190.63 329 222.89 320 256 320s65.37 9 90.83 25.34A122.9 122.9 0 0 1 382 378.78 175.45 175.45 0 0 1 256 432"), fill = Black)
            }
        }
        val Add: ImageVector by lazy {
            icon("add", 512f, 512f) {
            addPath(pathData = parse("M256 112v288M400 256H112"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val AddCircleOutline: ImageVector by lazy {
            icon("add-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M256 176v160M336 256H176"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Archive: ImageVector by lazy {
            icon("archive", 512f, 512f) {
            addPath(pathData = parse("M64 164v244a56 56 0 0 0 56 56h272a56 56 0 0 0 56-56V164a4 4 0 0 0-4-4H68a4 4 0 0 0-4 4m267 151.63-63.69 63.68a16 16 0 0 1-22.62 0L181 315.63c-6.09-6.09-6.65-16-.85-22.38a16 16 0 0 1 23.16-.56L240 329.37V224.45c0-8.61 6.62-16 15.23-16.43A16 16 0 0 1 272 224v105.37l36.69-36.68a16 16 0 0 1 23.16.56c5.8 6.37 5.24 16.29-.85 22.38"), fill = Black)
            addPath(pathData = parse("M64,48H448A32,32,0,0,1,480,80V96A32,32,0,0,1,448,128H64A32,32,0,0,1,32,96V80A32,32,0,0,1,64,48Z"), fill = Black)
            }
        }
        val ArrowDropDown: ImageVector by lazy {
            icon("caret-down", 512f, 512f) {
            addPath(pathData = parse("m98 190.06 139.78 163.12a24 24 0 0 0 36.44 0L414 190.06c13.34-15.57 2.28-39.62-18.22-39.62h-279.6c-20.5 0-31.56 24.05-18.18 39.62"), fill = Black)
            }
        }
        val ArrowUpward: ImageVector by lazy {
            icon("arrow-up", 512f, 512f) {
            addPath(pathData = parse("m112 244 144-144 144 144M256 120v292"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val AttachFile: ImageVector by lazy {
            icon("attach", 512f, 512f) {
            addPath(pathData = parse("M216.08 192v143.85a40.08 40.08 0 0 0 80.15 0l.13-188.55a67.94 67.94 0 1 0-135.87 0v189.82a95.51 95.51 0 1 0 191 0V159.74"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
        val AudioFile: ImageVector by lazy {
            icon("musical-notes", 512f, 512f) {
            addPath(pathData = parse("M421.84 37.37a25.86 25.86 0 0 0-22.6-4.46L199.92 86.49A32.3 32.3 0 0 0 176 118v226c0 6.74-4.36 12.56-11.11 14.83l-.12.05-52 18C92.88 383.53 80 402 80 423.91a55.54 55.54 0 0 0 23.23 45.63A54.78 54.78 0 0 0 135.34 480a55.8 55.8 0 0 0 17.75-2.93l.38-.13 21.84-7.94A47.84 47.84 0 0 0 208 423.91v-212c0-7.29 4.77-13.21 12.16-15.07l.21-.06L395 150.14a4 4 0 0 1 5 3.86v141.93c0 6.75-4.25 12.38-11.11 14.68l-.25.09-50.89 18.11A49.09 49.09 0 0 0 304 375.92a55.67 55.67 0 0 0 23.23 45.8 54.63 54.63 0 0 0 49.88 7.35l.36-.12 21.84-7.95A47.83 47.83 0 0 0 432 375.92V58a25.74 25.74 0 0 0-10.16-20.63"), fill = Black)
            }
        }
        val Book: ImageVector by lazy {
            icon("book", 512f, 512f) {
            addPath(pathData = parse("M202.24 74C166.11 56.75 115.61 48.3 48 48a31.36 31.36 0 0 0-17.92 5.33A32 32 0 0 0 16 79.9V366c0 19.34 13.76 33.93 32 33.93 71.07 0 142.36 6.64 185.06 47a4.11 4.11 0 0 0 6.94-3V106.82a15.9 15.9 0 0 0-5.46-12A143 143 0 0 0 202.24 74M481.92 53.3A31.33 31.33 0 0 0 464 48c-67.61.3-118.11 8.71-154.24 26a143.3 143.3 0 0 0-32.31 20.78 15.93 15.93 0 0 0-5.45 12v337.13a3.93 3.93 0 0 0 6.68 2.81c25.67-25.5 70.72-46.82 185.36-46.81a32 32 0 0 0 32-32v-288a32 32 0 0 0-14.12-26.61"), fill = Black)
            }
        }
        val Calculate: ImageVector by lazy {
            icon("calculator", 512f, 512f) {
            addPath(pathData = parse("M416 80a48.05 48.05 0 0 0-48-48H144a48.05 48.05 0 0 0-48 48v352a48.05 48.05 0 0 0 48 48h224a48.05 48.05 0 0 0 48-48ZM168 432a24 24 0 1 1 24-24 24 24 0 0 1-24 24m0-80a24 24 0 1 1 24-24 24 24 0 0 1-24 24m0-80a24 24 0 1 1 24-24 24 24 0 0 1-24 24m88 160a24 24 0 1 1 24-24 24 24 0 0 1-24 24m0-80a24 24 0 1 1 24-24 24 24 0 0 1-24 24m0-80a24 24 0 1 1 24-24 24 24 0 0 1-24 24m112 136a24 24 0 0 1-48 0v-80a24 24 0 0 1 48 0Zm-24-136a24 24 0 1 1 24-24 24 24 0 0 1-24 24m19.31-100.69A16 16 0 0 1 352 176H160a16 16 0 0 1-16-16V96a16 16 0 0 1 16-16h192a16 16 0 0 1 16 16v64a16 16 0 0 1-4.69 11.31"), fill = Black)
            }
        }
        val Cancel: ImageVector by lazy {
            icon("close-circle", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.31 48 48 141.31 48 256s93.31 208 208 208 208-93.31 208-208S370.69 48 256 48m75.31 260.69a16 16 0 1 1-22.62 22.62L256 278.63l-52.69 52.68a16 16 0 0 1-22.62-22.62L233.37 256l-52.68-52.69a16 16 0 0 1 22.62-22.62L256 233.37l52.69-52.68a16 16 0 0 1 22.62 22.62L278.63 256Z"), fill = Black)
            }
        }
        val ChatBubbleOutline: ImageVector by lazy {
            icon("chatbubble-outline", 512f, 512f) {
            addPath(pathData = parse("M87.49 380c1.19-4.38-1.44-10.47-3.95-14.86a45 45 0 0 0-2.54-3.8 199.8 199.8 0 0 1-33-110C47.65 139.09 140.73 48 255.83 48 356.21 48 440 117.54 459.58 209.85a199 199 0 0 1 4.42 41.64c0 112.41-89.49 204.93-204.59 204.93-18.3 0-43-4.6-56.47-8.37s-26.92-8.77-30.39-10.11a31.1 31.1 0 0 0-11.12-2.07 30.7 30.7 0 0 0-12.09 2.43l-67.83 24.48a16 16 0 0 1-4.67 1.22 9.6 9.6 0 0 1-9.57-9.74 16 16 0 0 1 .6-3.29Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
        val Check: ImageVector by lazy {
            icon("checkmark", 512f, 512f) {
            addPath(pathData = parse("M416 128 192 384l-96-96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val CheckBox: ImageVector by lazy {
            icon("checkbox", 512f, 512f) {
            addPath(pathData = parse("M400 48H112a64.07 64.07 0 0 0-64 64v288a64.07 64.07 0 0 0 64 64h288a64.07 64.07 0 0 0 64-64V112a64.07 64.07 0 0 0-64-64m-35.75 138.29-134.4 160a16 16 0 0 1-12 5.71h-.27a16 16 0 0 1-11.89-5.3l-57.6-64a16 16 0 1 1 23.78-21.4l45.29 50.32 122.59-145.91a16 16 0 0 1 24.5 20.58"), fill = Black)
            }
        }
        val CheckBoxOutlineBlank: ImageVector by lazy {
            icon("square-outline", 512f, 512f) {
            addPath(pathData = parse("M416 448H96a32.09 32.09 0 0 1-32-32V96a32.09 32.09 0 0 1 32-32h320a32.09 32.09 0 0 1 32 32v320a32.09 32.09 0 0 1-32 32"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val CheckCircle: ImageVector by lazy {
            icon("checkmark-circle", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.31 48 48 141.31 48 256s93.31 208 208 208 208-93.31 208-208S370.69 48 256 48m108.25 138.29-134.4 160a16 16 0 0 1-12 5.71h-.27a16 16 0 0 1-11.89-5.3l-57.6-64a16 16 0 1 1 23.78-21.4l45.29 50.32 122.59-145.91a16 16 0 0 1 24.5 20.58"), fill = Black)
            }
        }
        val CheckCircleOutline: ImageVector by lazy {
            icon("checkmark-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M352 176 217.6 336 160 272"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Checklist: ImageVector by lazy {
            icon("checkbox", 512f, 512f) {
            addPath(pathData = parse("M400 48H112a64.07 64.07 0 0 0-64 64v288a64.07 64.07 0 0 0 64 64h288a64.07 64.07 0 0 0 64-64V112a64.07 64.07 0 0 0-64-64m-35.75 138.29-134.4 160a16 16 0 0 1-12 5.71h-.27a16 16 0 0 1-11.89-5.3l-57.6-64a16 16 0 1 1 23.78-21.4l45.29 50.32 122.59-145.91a16 16 0 0 1 24.5 20.58"), fill = Black)
            }
        }
        val ChevronLeft: ImageVector by lazy {
            icon("chevron-back", 512f, 512f) {
            addPath(pathData = parse("M328 112 184 256l144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val ChevronRight: ImageVector by lazy {
            icon("chevron-forward", 512f, 512f) {
            addPath(pathData = parse("m184 112 144 144-144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Close: ImageVector by lazy {
            icon("close", 512f, 512f) {
            addPath(pathData = parse("m289.94 256 95-95A24 24 0 0 0 351 127l-95 95-95-95a24 24 0 0 0-34 34l95 95-95 95a24 24 0 1 0 34 34l95-95 95 95a24 24 0 0 0 34-34Z"), fill = Black)
            }
        }
        val ContentCopy: ImageVector by lazy {
            icon("copy", 512f, 512f) {
            addPath(pathData = parse("M408 480H184a72 72 0 0 1-72-72V184a72 72 0 0 1 72-72h224a72 72 0 0 1 72 72v224a72 72 0 0 1-72 72"), fill = Black)
            addPath(pathData = parse("M160 80h235.88A72.12 72.12 0 0 0 328 32H104a72 72 0 0 0-72 72v224a72.12 72.12 0 0 0 48 67.88V160a80 80 0 0 1 80-80"), fill = Black)
            }
        }
        val Delete: ImageVector by lazy {
            icon("trash", 512f, 512f) {
            addPath(pathData = parse("M296 64h-80a7.91 7.91 0 0 0-8 8v24h96V72a7.91 7.91 0 0 0-8-8"))
            addPath(pathData = parse("M432 96h-96V72a40 40 0 0 0-40-40h-80a40 40 0 0 0-40 40v24H80a16 16 0 0 0 0 32h17l19 304.92c1.42 26.85 22 47.08 48 47.08h184c26.13 0 46.3-19.78 48-47l19-305h17a16 16 0 0 0 0-32M192.57 416H192a16 16 0 0 1-16-15.43l-8-224a16 16 0 1 1 32-1.14l8 224A16 16 0 0 1 192.57 416M272 400a16 16 0 0 1-32 0V176a16 16 0 0 1 32 0Zm32-304h-96V72a7.91 7.91 0 0 1 8-8h80a7.91 7.91 0 0 1 8 8Zm32 304.57A16 16 0 0 1 320 416h-.58A16 16 0 0 1 304 399.43l8-224a16 16 0 1 1 32 1.14Z"), fill = Black)
            }
        }
        val Description: ImageVector by lazy {
            icon("document-text", 512f, 512f) {
            addPath(pathData = parse("M428 224H288a48 48 0 0 1-48-48V36a4 4 0 0 0-4-4h-92a64 64 0 0 0-64 64v320a64 64 0 0 0 64 64h224a64 64 0 0 0 64-64V228a4 4 0 0 0-4-4m-92 160H176a16 16 0 0 1 0-32h160a16 16 0 0 1 0 32m0-80H176a16 16 0 0 1 0-32h160a16 16 0 0 1 0 32"), fill = Black)
            addPath(pathData = parse("M419.22 188.59 275.41 44.78a2 2 0 0 0-3.41 1.41V176a16 16 0 0 0 16 16h129.81a2 2 0 0 0 1.41-3.41"), fill = Black)
            }
        }
        val Download: ImageVector by lazy {
            icon("download", 512f, 512f) {
            addPath(pathData = parse("M376 160H272v153.37l52.69-52.68a16 16 0 0 1 22.62 22.62l-80 80a16 16 0 0 1-22.62 0l-80-80a16 16 0 0 1 22.62-22.62L240 313.37V160H136a56.06 56.06 0 0 0-56 56v208a56.06 56.06 0 0 0 56 56h240a56.06 56.06 0 0 0 56-56V216a56.06 56.06 0 0 0-56-56M272 48a16 16 0 0 0-32 0v112h32Z"), fill = Black)
            }
        }
        val DownloadForOffline: ImageVector by lazy {
            icon("arrow-down-circle", 512f, 512f) {
            addPath(pathData = parse("M256 464c114.87 0 208-93.13 208-208S370.87 48 256 48 48 141.13 48 256s93.13 208 208 208m-91.36-212.65a16 16 0 0 1 22.63-.09L240 303.58V170a16 16 0 0 1 32 0v133.58l52.73-52.32A16 16 0 1 1 347.27 274l-80 79.39a16 16 0 0 1-22.54 0l-80-79.39a16 16 0 0 1-.09-22.65"), fill = Black)
            }
        }
        val Edit: ImageVector by lazy {
            icon("create", 512f, 512f) {
            addPath(pathData = parse("M459.94 53.25a16.06 16.06 0 0 0-23.22-.56L424.35 65a8 8 0 0 0 0 11.31l11.34 11.32a8 8 0 0 0 11.34 0l12.06-12c6.1-6.09 6.67-16.01.85-22.38M399.34 90 218.82 270.2a9 9 0 0 0-2.31 3.93L208.16 299a3.91 3.91 0 0 0 4.86 4.86l24.85-8.35a9 9 0 0 0 3.93-2.31L422 112.66a9 9 0 0 0 0-12.66l-9.95-10a9 9 0 0 0-12.71 0"), fill = Black)
            addPath(pathData = parse("M386.34 193.66 264.45 315.79A41.1 41.1 0 0 1 247.58 326l-25.9 8.67a35.92 35.92 0 0 1-44.33-44.33l8.67-25.9a41.1 41.1 0 0 1 10.19-16.87l122.13-121.91a8 8 0 0 0-5.65-13.66H104a56 56 0 0 0-56 56v240a56 56 0 0 0 56 56h240a56 56 0 0 0 56-56V199.31a8 8 0 0 0-13.66-5.65"), fill = Black)
            }
        }
        val ErrorOutline: ImageVector by lazy {
            icon("alert-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M250.26 166.05 256 288l5.73-121.95a5.74 5.74 0 0 0-5.79-6h0a5.74 5.74 0 0 0-5.68 6"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M256 367.91a20 20 0 1 1 20-20 20 20 0 0 1-20 20"), fill = Black)
            }
        }
        val Event: ImageVector by lazy {
            icon("calendar", 512f, 512f) {
            addPath(pathData = parse("M480 128a64 64 0 0 0-64-64h-16V48.45c0-8.61-6.62-16-15.23-16.43A16 16 0 0 0 368 48v16H144V48.45c0-8.61-6.62-16-15.23-16.43A16 16 0 0 0 112 48v16H96a64 64 0 0 0-64 64v12a4 4 0 0 0 4 4h440a4 4 0 0 0 4-4ZM32 416a64 64 0 0 0 64 64h320a64 64 0 0 0 64-64V179a3 3 0 0 0-3-3H35a3 3 0 0 0-3 3Zm344-208a24 24 0 1 1-24 24 24 24 0 0 1 24-24m0 80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m-80-80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m0 80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m0 80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m-80-80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m0 80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m-80-80a24 24 0 1 1-24 24 24 24 0 0 1 24-24m0 80a24 24 0 1 1-24 24 24 24 0 0 1 24-24"), fill = Black)
            }
        }
        val EventAvailable: ImageVector by lazy {
            icon("calendar-clear", 512f, 512f) {
            addPath(pathData = parse("M480 128a64 64 0 0 0-64-64h-16V48.45c0-8.61-6.62-16-15.23-16.43A16 16 0 0 0 368 48v16H144V48.45c0-8.61-6.62-16-15.23-16.43A16 16 0 0 0 112 48v16H96a64 64 0 0 0-64 64v12a4 4 0 0 0 4 4h440a4 4 0 0 0 4-4ZM32 416a64 64 0 0 0 64 64h320a64 64 0 0 0 64-64V180a4 4 0 0 0-4-4H36a4 4 0 0 0-4 4Z"), fill = Black)
            }
        }
        val ExpandLess: ImageVector by lazy {
            icon("chevron-up", 512f, 512f) {
            addPath(pathData = parse("m112 328 144-144 144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val ExpandMore: ImageVector by lazy {
            icon("chevron-down", 512f, 512f) {
            addPath(pathData = parse("m112 184 144 144 144-144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Feedback: ImageVector by lazy {
            icon("chatbox-ellipses", 512f, 512f) {
            addPath(pathData = parse("M408 48H104a72.08 72.08 0 0 0-72 72v192a72.08 72.08 0 0 0 72 72h24v64a16 16 0 0 0 26.25 12.29L245.74 384H408a72.08 72.08 0 0 0 72-72V120a72.08 72.08 0 0 0-72-72M160 248a32 32 0 1 1 32-32 32 32 0 0 1-32 32m96 0a32 32 0 1 1 32-32 32 32 0 0 1-32 32m96 0a32 32 0 1 1 32-32 32 32 0 0 1-32 32"), fill = Black)
            }
        }
        val FileCopy: ImageVector by lazy {
            icon("copy", 512f, 512f) {
            addPath(pathData = parse("M408 480H184a72 72 0 0 1-72-72V184a72 72 0 0 1 72-72h224a72 72 0 0 1 72 72v224a72 72 0 0 1-72 72"), fill = Black)
            addPath(pathData = parse("M160 80h235.88A72.12 72.12 0 0 0 328 32H104a72 72 0 0 0-72 72v224a72.12 72.12 0 0 0 48 67.88V160a80 80 0 0 1 80-80"), fill = Black)
            }
        }
        val Folder: ImageVector by lazy {
            icon("folder", 512f, 512f) {
            addPath(pathData = parse("M496 152a56 56 0 0 0-56-56H220.11a23.9 23.9 0 0 1-13.31-4L179 73.41A55.77 55.77 0 0 0 147.89 64H72a56 56 0 0 0-56 56v48a8 8 0 0 0 8 8h464a8 8 0 0 0 8-8ZM16 392a56 56 0 0 0 56 56h368a56 56 0 0 0 56-56V216a8 8 0 0 0-8-8H24a8 8 0 0 0-8 8Z"), fill = Black)
            }
        }
        val GridView: ImageVector by lazy {
            icon("grid", 512f, 512f) {
            addPath(pathData = parse("M204 240H68a36 36 0 0 1-36-36V68a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M444 240H308a36 36 0 0 1-36-36V68a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M204 480H68a36 36 0 0 1-36-36V308a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M444 480H308a36 36 0 0 1-36-36V308a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36"), fill = Black)
            }
        }
        val Groups: ImageVector by lazy {
            icon("people", 512f, 512f) {
            addPath(pathData = parse("M336 256c-20.56 0-40.44-9.18-56-25.84-15.13-16.25-24.37-37.92-26-61-1.74-24.62 5.77-47.26 21.14-63.76S312 80 336 80c23.83 0 45.38 9.06 60.7 25.52 15.47 16.62 23 39.22 21.26 63.63-1.67 23.11-10.9 44.77-26 61C376.44 246.82 356.57 256 336 256M467.83 432H204.18a27.71 27.71 0 0 1-22-10.67 30.22 30.22 0 0 1-5.26-25.79c8.42-33.81 29.28-61.85 60.32-81.08C264.79 297.4 299.86 288 336 288c36.85 0 71 9 98.71 26.05 31.11 19.13 52 47.33 60.38 81.55a30.27 30.27 0 0 1-5.32 25.78A27.68 27.68 0 0 1 467.83 432M147 260c-35.19 0-66.13-32.72-69-72.93-1.42-20.6 5-39.65 18-53.62 12.86-13.83 31-21.45 51-21.45s38 7.66 50.93 21.57c13.1 14.08 19.5 33.09 18 53.52-2.87 40.2-33.8 72.91-68.93 72.91M212.66 291.45c-17.59-8.6-40.42-12.9-65.65-12.9-29.46 0-58.07 7.68-80.57 21.62-25.51 15.83-42.67 38.88-49.6 66.71a27.39 27.39 0 0 0 4.79 23.36A25.32 25.32 0 0 0 41.72 400h111a8 8 0 0 0 7.87-6.57c.11-.63.25-1.26.41-1.88 8.48-34.06 28.35-62.84 57.71-83.82a8 8 0 0 0-.63-13.39c-1.57-.92-3.37-1.89-5.42-2.89"), fill = Black)
            }
        }
        val History: ImageVector by lazy {
            icon("time", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.13 48 48 141.13 48 256s93.13 208 208 208 208-93.13 208-208S370.87 48 256 48m96 240h-96a16 16 0 0 1-16-16V128a16 16 0 0 1 32 0v128h80a16 16 0 0 1 0 32"), fill = Black)
            }
        }
        val Home: ImageVector by lazy {
            icon("home", 512f, 512f) {
            addPath(pathData = parse("M261.56 101.28a8 8 0 0 0-11.06 0L66.4 277.15a8 8 0 0 0-2.47 5.79L63.9 448a32 32 0 0 0 32 32H192a16 16 0 0 0 16-16V328a8 8 0 0 1 8-8h80a8 8 0 0 1 8 8v136a16 16 0 0 0 16 16h96.06a32 32 0 0 0 32-32V282.94a8 8 0 0 0-2.47-5.79Z"), fill = Black)
            addPath(pathData = parse("m490.91 244.15-74.8-71.56V64a16 16 0 0 0-16-16h-48a16 16 0 0 0-16 16v32l-57.92-55.38C272.77 35.14 264.71 32 256 32c-8.68 0-16.72 3.14-22.14 8.63l-212.7 203.5c-6.22 6-7 15.87-1.34 22.37A16 16 0 0 0 43 267.56L250.5 69.28a8 8 0 0 1 11.06 0l207.52 198.28a16 16 0 0 0 22.59-.44c6.14-6.36 5.63-16.86-.76-22.97"), fill = Black)
            }
        }
        val Image: ImageVector by lazy {
            icon("image", 512f, 512f) {
            addPath(pathData = parse("M416 64H96a64.07 64.07 0 0 0-64 64v256a64.07 64.07 0 0 0 64 64h320a64.07 64.07 0 0 0 64-64V128a64.07 64.07 0 0 0-64-64m-80 64a48 48 0 1 1-48 48 48.05 48.05 0 0 1 48-48M96 416a32 32 0 0 1-32-32v-67.63l94.84-84.3a48.06 48.06 0 0 1 65.8 1.9l64.95 64.81L172.37 416Zm352-32a32 32 0 0 1-32 32H217.63l121.42-121.42a47.72 47.72 0 0 1 61.64-.16L448 333.84Z"), fill = Black)
            }
        }
        val KeyboardArrowDown: ImageVector by lazy {
            icon("chevron-down", 512f, 512f) {
            addPath(pathData = parse("m112 184 144 144 144-144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val KeyboardArrowUp: ImageVector by lazy {
            icon("chevron-up", 512f, 512f) {
            addPath(pathData = parse("m112 328 144-144 144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val KeyboardHide: ImageVector by lazy {
            icon("chevron-down-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M256 64C150 64 64 150 64 256s86 192 192 192 192-86 192-192S362 64 256 64Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("m352 216-96 96-96-96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Layers: ImageVector by lazy {
            icon("layers", 512f, 512f) {
            addPath(pathData = parse("M256 256c-13.47 0-26.94-2.39-37.44-7.17l-148-67.49C63.79 178.26 48 169.25 48 152.24s15.79-26 22.58-29.12l149.28-68.07c20.57-9.4 51.61-9.4 72.19 0l149.37 68.07c6.79 3.09 22.58 12.1 22.58 29.12s-15.79 26-22.58 29.11l-148 67.48C282.94 253.61 269.47 256 256 256m176.76-100.86"), fill = Black)
            addPath(pathData = parse("M441.36 226.81 426.27 220l-38.77 17.74-94 43c-10.5 4.8-24 7.19-37.44 7.19s-26.93-2.39-37.42-7.19l-94.07-43L85.79 220l-15.22 6.84C63.79 229.93 48 239 48 256s15.79 26.08 22.56 29.17l148 67.63C229 357.6 242.49 360 256 360s26.94-2.4 37.44-7.19l147.87-67.61c6.81-3.09 22.69-12.11 22.69-29.2s-15.77-26.07-22.64-29.19"), fill = Black)
            addPath(pathData = parse("m441.36 330.8-15.09-6.8-38.77 17.73-94 42.95c-10.5 4.78-24 7.18-37.44 7.18s-26.93-2.39-37.42-7.18l-94.07-43L85.79 324l-15.22 6.84C63.79 333.93 48 343 48 360s15.79 26.07 22.56 29.15l148 67.59C229 461.52 242.54 464 256 464s26.88-2.48 37.38-7.27l147.92-67.57c6.82-3.08 22.7-12.1 22.7-29.16s-15.77-26.07-22.64-29.2"), fill = Black)
            }
        }
        val LibraryBooks: ImageVector by lazy {
            icon("library", 512f, 512f) {
            addPath(pathData = parse("M64 480H48a32 32 0 0 1-32-32V112a32 32 0 0 1 32-32h16a32 32 0 0 1 32 32v336a32 32 0 0 1-32 32M240 176a32 32 0 0 0-32-32h-64a32 32 0 0 0-32 32v28a4 4 0 0 0 4 4h120a4 4 0 0 0 4-4ZM112 448a32 32 0 0 0 32 32h64a32 32 0 0 0 32-32v-30a2 2 0 0 0-2-2H114a2 2 0 0 0-2 2Z"), fill = Black)
            addPath(pathData = parse("M114,240H238A2,2,0,0,1,240,242V382A2,2,0,0,1,238,384H114A2,2,0,0,1,112,382V242A2,2,0,0,1,114,240Z"), fill = Black)
            addPath(pathData = parse("M320 480h-32a32 32 0 0 1-32-32V64a32 32 0 0 1 32-32h32a32 32 0 0 1 32 32v384a32 32 0 0 1-32 32M495.89 445.45l-32.23-340c-1.48-15.65-16.94-27-34.53-25.31l-31.85 3c-17.59 1.67-30.65 15.71-29.17 31.36l32.23 340c1.48 15.65 16.94 27 34.53 25.31l31.85-3c17.59-1.67 30.65-15.71 29.17-31.36"), fill = Black)
            }
        }
        val LocalOffer: ImageVector by lazy {
            icon("pricetag", 512f, 512f) {
            addPath(pathData = parse("M467 45.2A44.45 44.45 0 0 0 435.29 32H312.36a30.63 30.63 0 0 0-21.52 8.89L45.09 286.59a44.82 44.82 0 0 0 0 63.32l117 117a44.83 44.83 0 0 0 63.34 0l245.65-245.6A30.6 30.6 0 0 0 480 199.8v-123a44.24 44.24 0 0 0-13-31.6M384 160a32 32 0 1 1 32-32 32 32 0 0 1-32 32"), fill = Black)
            }
        }
        val Lock: ImageVector by lazy {
            icon("lock-closed", 512f, 512f) {
            addPath(pathData = parse("M368 192h-16v-80a96 96 0 1 0-192 0v80h-16a64.07 64.07 0 0 0-64 64v176a64.07 64.07 0 0 0 64 64h224a64.07 64.07 0 0 0 64-64V256a64.07 64.07 0 0 0-64-64m-48 0H192v-80a64 64 0 1 1 128 0Z"), fill = Black)
            }
        }
        val Logout: ImageVector by lazy {
            icon("log-out", 512f, 512f) {
            addPath(pathData = parse("M160 256a16 16 0 0 1 16-16h144V136c0-32-33.79-56-64-56H104a56.06 56.06 0 0 0-56 56v240a56.06 56.06 0 0 0 56 56h160a56.06 56.06 0 0 0 56-56V272H176a16 16 0 0 1-16-16M459.31 244.69l-80-80a16 16 0 0 0-22.62 22.62L409.37 240H320v32h89.37l-52.68 52.69a16 16 0 1 0 22.62 22.62l80-80a16 16 0 0 0 0-22.62"), fill = Black)
            }
        }
        val MenuBook: ImageVector by lazy {
            icon("book", 512f, 512f) {
            addPath(pathData = parse("M202.24 74C166.11 56.75 115.61 48.3 48 48a31.36 31.36 0 0 0-17.92 5.33A32 32 0 0 0 16 79.9V366c0 19.34 13.76 33.93 32 33.93 71.07 0 142.36 6.64 185.06 47a4.11 4.11 0 0 0 6.94-3V106.82a15.9 15.9 0 0 0-5.46-12A143 143 0 0 0 202.24 74M481.92 53.3A31.33 31.33 0 0 0 464 48c-67.61.3-118.11 8.71-154.24 26a143.3 143.3 0 0 0-32.31 20.78 15.93 15.93 0 0 0-5.45 12v337.13a3.93 3.93 0 0 0 6.68 2.81c25.67-25.5 70.72-46.82 185.36-46.81a32 32 0 0 0 32-32v-288a32 32 0 0 0-14.12-26.61"), fill = Black)
            }
        }
        val MoreVert: ImageVector by lazy {
            icon("ellipsis-vertical", 512f, 512f) {
            addPath(pathData = parse("M208,256A48,48,0,1,0,304,256A48,48,0,1,0,208,256Z"), fill = Black)
            addPath(pathData = parse("M208,416A48,48,0,1,0,304,416A48,48,0,1,0,208,416Z"), fill = Black)
            addPath(pathData = parse("M208,96A48,48,0,1,0,304,96A48,48,0,1,0,208,96Z"), fill = Black)
            }
        }
        val Movie: ImageVector by lazy {
            icon("film", 512f, 512f) {
            addPath(pathData = parse("M436 80H76a44.05 44.05 0 0 0-44 44v264a44.05 44.05 0 0 0 44 44h360a44.05 44.05 0 0 0 44-44V124a44.05 44.05 0 0 0-44-44M112 388a12 12 0 0 1-12 12H76a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12H76a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12H76a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12H76a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm241.68 124H158.32a16 16 0 0 1 0-32h195.36a16 16 0 1 1 0 32M448 388a12 12 0 0 1-12 12h-24a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12h-24a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12h-24a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Zm0-80a12 12 0 0 1-12 12h-24a12 12 0 0 1-12-12v-24a12 12 0 0 1 12-12h24a12 12 0 0 1 12 12Z"), fill = Black)
            }
        }
        val NoteAdd: ImageVector by lazy {
            icon("document-outline", 512f, 512f) {
            addPath(pathData = parse("M416 221.25V416a48 48 0 0 1-48 48H144a48 48 0 0 1-48-48V96a48 48 0 0 1 48-48h98.75a32 32 0 0 1 22.62 9.37l141.26 141.26a32 32 0 0 1 9.37 22.62Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M256 56v120a32 32 0 0 0 32 32h120"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Notifications: ImageVector by lazy {
            icon("notifications", 512f, 512f) {
            addPath(pathData = parse("M440.08 341.31c-1.66-2-3.29-4-4.89-5.93-22-26.61-35.31-42.67-35.31-118 0-39-9.33-71-27.72-95-13.56-17.73-31.89-31.18-56.05-41.12a3 3 0 0 1-.82-.67C306.6 51.49 282.82 32 256 32s-50.59 19.49-59.28 48.56a3.1 3.1 0 0 1-.81.65c-56.38 23.21-83.78 67.74-83.78 136.14 0 75.36-13.29 91.42-35.31 118-1.6 1.93-3.23 3.89-4.89 5.93a35.16 35.16 0 0 0-4.65 37.62c6.17 13 19.32 21.07 34.33 21.07H410.5c14.94 0 28-8.06 34.19-21a35.17 35.17 0 0 0-4.61-37.66M256 480a80.06 80.06 0 0 0 70.44-42.13 4 4 0 0 0-3.54-5.87H189.12a4 4 0 0 0-3.55 5.87A80.06 80.06 0 0 0 256 480"), fill = Black)
            }
        }
        val NotificationsOff: ImageVector by lazy {
            icon("notifications-off", 512f, 512f) {
            addPath(pathData = parse("M448 464a15.92 15.92 0 0 1-11.31-4.69l-384-384a16 16 0 0 1 22.62-22.62l384 384A16 16 0 0 1 448 464M440.08 341.31c-1.66-2-3.29-4-4.89-5.93-22-26.61-35.31-42.67-35.31-118 0-39-9.33-71-27.72-95-13.56-17.73-31.89-31.18-56.05-41.12a3 3 0 0 1-.82-.67C306.6 51.49 282.82 32 256 32s-50.59 19.49-59.28 48.56a3.1 3.1 0 0 1-.81.65 158 158 0 0 0-21.88 11 8 8 0 0 0-1.49 12.49l261.78 261.74a8 8 0 0 0 13.6-6.63 35.4 35.4 0 0 0-7.84-18.5M112.14 217.35c0 75.36-13.29 91.42-35.31 118-1.6 1.93-3.23 3.89-4.89 5.93a35.16 35.16 0 0 0-4.65 37.62c6.17 13 19.32 21.07 34.33 21.07H312.8a8 8 0 0 0 5.66-13.66l-192-192a8 8 0 0 0-13.62 5q-.7 8.69-.7 18.04M256 480a80.06 80.06 0 0 0 70.44-42.13 4 4 0 0 0-3.54-5.87H189.12a4 4 0 0 0-3.55 5.87A80.06 80.06 0 0 0 256 480"), fill = Black)
            }
        }
        val OpenInBrowser: ImageVector by lazy {
            icon("open-outline", 512f, 512f) {
            addPath(pathData = parse("M384 224v184a40 40 0 0 1-40 40H104a40 40 0 0 1-40-40V168a40 40 0 0 1 40-40h167.48M336 64h112v112M224 288 440 72"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val PictureAsPdf: ImageVector by lazy {
            icon("document-text", 512f, 512f) {
            addPath(pathData = parse("M428 224H288a48 48 0 0 1-48-48V36a4 4 0 0 0-4-4h-92a64 64 0 0 0-64 64v320a64 64 0 0 0 64 64h224a64 64 0 0 0 64-64V228a4 4 0 0 0-4-4m-92 160H176a16 16 0 0 1 0-32h160a16 16 0 0 1 0 32m0-80H176a16 16 0 0 1 0-32h160a16 16 0 0 1 0 32"), fill = Black)
            addPath(pathData = parse("M419.22 188.59 275.41 44.78a2 2 0 0 0-3.41 1.41V176a16 16 0 0 0 16 16h129.81a2 2 0 0 0 1.41-3.41"), fill = Black)
            }
        }
        val PushPin: ImageVector by lazy {
            icon("pin", 512f, 512f) {
            addPath(pathData = parse("M336 96a80 80 0 1 0-96 78.39v283.17a32.1 32.1 0 0 0 2.49 12.38l10.07 24a3.92 3.92 0 0 0 6.88 0l10.07-24a32.1 32.1 0 0 0 2.49-12.38V174.39A80.13 80.13 0 0 0 336 96m-56 0a24 24 0 1 1 24-24 24 24 0 0 1-24 24"), fill = Black)
            }
        }
        val RadioButtonChecked: ImageVector by lazy {
            icon("radio-button-on", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M112,256A144,144,0,1,0,400,256A144,144,0,1,0,112,256Z"), fill = Black)
            }
        }
        val RadioButtonUnchecked: ImageVector by lazy {
            icon("radio-button-off", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            }
        }
        val Refresh: ImageVector by lazy {
            icon("refresh", 512f, 512f) {
            addPath(pathData = parse("M320 146s24.36-12-64-12a160 160 0 1 0 160 160"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("m256 58 80 80-80 80"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val RemoveCircleOutline: ImageVector by lazy {
            icon("remove-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M336 256H176"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Schedule: ImageVector by lazy {
            icon("time", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.13 48 48 141.13 48 256s93.13 208 208 208 208-93.13 208-208S370.87 48 256 48m96 240h-96a16 16 0 0 1-16-16V128a16 16 0 0 1 32 0v128h80a16 16 0 0 1 0 32"), fill = Black)
            }
        }
        val Search: ImageVector by lazy {
            icon("search", 512f, 512f) {
            addPath(pathData = parse("M456.69 421.39 362.6 327.3a173.8 173.8 0 0 0 34.84-104.58C397.44 126.38 319.06 48 222.72 48S48 126.38 48 222.72s78.38 174.72 174.72 174.72A173.8 173.8 0 0 0 327.3 362.6l94.09 94.09a25 25 0 0 0 35.3-35.3M97.92 222.72a124.8 124.8 0 1 1 124.8 124.8 124.95 124.95 0 0 1-124.8-124.8"), fill = Black)
            }
        }
        val Share: ImageVector by lazy {
            icon("share-social", 512f, 512f) {
            addPath(pathData = parse("M384 336a63.78 63.78 0 0 0-46.12 19.7l-148-83.27a63.85 63.85 0 0 0 0-32.86l148-83.27a63.8 63.8 0 1 0-15.73-27.87l-148 83.27a64 64 0 1 0 0 88.6l148 83.27A64 64 0 1 0 384 336"), fill = Black)
            }
        }
        val Shuffle: ImageVector by lazy {
            icon("shuffle", 512f, 512f) {
            addPath(pathData = parse("m400 304 48 48-48 48M400 112l48 48-48 48M64 352h85.19a80 80 0 0 0 66.56-35.62L256 256"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M64 160h85.19a80 80 0 0 1 66.56 35.62l80.5 120.76A80 80 0 0 0 362.81 352H416M416 160h-53.19a80 80 0 0 0-66.56 35.62L288 208"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val SignalCellularAlt: ImageVector by lazy {
            icon("cellular", 512f, 512f) {
            addPath(pathData = parse("M472 432h-48a24 24 0 0 1-24-24V104a24 24 0 0 1 24-24h48a24 24 0 0 1 24 24v304a24 24 0 0 1-24 24M344 432h-48a24 24 0 0 1-24-24V184a24 24 0 0 1 24-24h48a24 24 0 0 1 24 24v224a24 24 0 0 1-24 24M216 432h-48a24 24 0 0 1-24-24V248a24 24 0 0 1 24-24h48a24 24 0 0 1 24 24v160a24 24 0 0 1-24 24M88 432H40a24 24 0 0 1-24-24v-96a24 24 0 0 1 24-24h48a24 24 0 0 1 24 24v96a24 24 0 0 1-24 24"), fill = Black)
            }
        }
        val Slideshow: ImageVector by lazy {
            icon("easel", 512f, 512f) {
            addPath(pathData = parse("M92,112H420A12,12,0,0,1,432,124V308A12,12,0,0,1,420,320H92A12,12,0,0,1,80,308V124A12,12,0,0,1,92,112Z"), fill = Black)
            addPath(pathData = parse("M432 64H272V48a16 16 0 0 0-32 0v16H80a48.05 48.05 0 0 0-48 48v208a48.05 48.05 0 0 0 48 48h42.79l-26.17 91.6a16 16 0 1 0 30.76 8.8L156.07 368H240v48a16 16 0 0 0 32 0v-48h83.93l28.69 100.4a16 16 0 1 0 30.76-8.8L389.21 368H432a48.05 48.05 0 0 0 48-48V112a48.05 48.05 0 0 0-48-48m16 256a16 16 0 0 1-16 16H80a16 16 0 0 1-16-16V112a16 16 0 0 1 16-16h352a16 16 0 0 1 16 16Z"), fill = Black)
            }
        }
        val Star: ImageVector by lazy {
            icon("star", 512f, 512f) {
            addPath(pathData = parse("M394 480a16 16 0 0 1-9.39-3L256 383.76 127.39 477a16 16 0 0 1-24.55-18.08L153 310.35 23 221.2a16 16 0 0 1 9-29.2h160.38l48.4-148.95a16 16 0 0 1 30.44 0l48.4 149H480a16 16 0 0 1 9.05 29.2L359 310.35l50.13 148.53A16 16 0 0 1 394 480"), fill = Black)
            }
        }
        val StarBorder: ImageVector by lazy {
            icon("star-outline", 512f, 512f) {
            addPath(pathData = parse("M480 208H308L256 48l-52 160H32l140 96-54 160 138-100 138 100-54-160Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val SwapVert: ImageVector by lazy {
            icon("swap-vertical", 512f, 512f) {
            addPath(pathData = parse("M464 208 352 96 240 208M352 113.13V416M48 304l112 112 112-112M160 398V96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val SystemUpdate: ImageVector by lazy {
            icon("cloud-download", 512f, 512f) {
            addPath(pathData = parse("M472.7 189.5c-13.26-8.43-29.83-14.56-48.08-17.93A16 16 0 0 1 412 159.28c-7.86-34.51-24.6-64.13-49.15-86.58C334.15 46.45 296.21 32 256 32c-35.35 0-68 11.08-94.37 32a150.1 150.1 0 0 0-41.95 52.83A16.05 16.05 0 0 1 108 125.8c-27.13 4.9-50.53 14.68-68.41 28.7C13.7 174.83 0 203.56 0 237.6 0 305 55.93 352 136 352h104V224.45c0-8.61 6.62-16 15.23-16.43A16 16 0 0 1 272 224v128h124c72.64 0 116-34.24 116-91.6 0-30.05-13.59-54.57-39.3-70.9M240 425.42l-36.7-36.64a16 16 0 0 0-22.6 22.65l64 63.89a16 16 0 0 0 22.6 0l64-63.89a16 16 0 0 0-22.6-22.65L272 425.42V352h-32Z"), fill = Black)
            }
        }
        val TableChart: ImageVector by lazy {
            icon("grid", 512f, 512f) {
            addPath(pathData = parse("M204 240H68a36 36 0 0 1-36-36V68a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M444 240H308a36 36 0 0 1-36-36V68a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M204 480H68a36 36 0 0 1-36-36V308a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36M444 480H308a36 36 0 0 1-36-36V308a36 36 0 0 1 36-36h136a36 36 0 0 1 36 36v136a36 36 0 0 1-36 36"), fill = Black)
            }
        }
        val Timer: ImageVector by lazy {
            icon("timer", 512f, 512f) {
            addPath(pathData = parse("M256 48C141.12 48 48 141.12 48 256s93.12 208 208 208 208-93.12 208-208S370.88 48 256 48m-82.33 114.34 105 71a32.5 32.5 0 0 1-37.25 53.26 33.2 33.2 0 0 1-8-8l-71-105a8.13 8.13 0 0 1 11.32-11.32ZM256 432c-97 0-176-78.95-176-176a174.55 174.55 0 0 1 53.87-126.72 14.15 14.15 0 1 1 19.64 20.37A146.53 146.53 0 0 0 108.3 256c0 81.44 66.26 147.7 147.7 147.7S403.7 337.44 403.7 256c0-76.67-58.72-139.88-133.55-147v55a14.15 14.15 0 1 1-28.3 0V94.15A14.15 14.15 0 0 1 256 80c97.05 0 176 79 176 176s-78.95 176-176 176"), fill = Black)
            }
        }
        val Undo: ImageVector by lazy {
            icon("arrow-undo", 512f, 512f) {
            addPath(pathData = parse("M448 440a16 16 0 0 1-12.61-6.15c-22.86-29.27-44.07-51.86-73.32-67C335 352.88 301 345.59 256 344.23V424a16 16 0 0 1-27 11.57l-176-168a16 16 0 0 1 0-23.14l176-168A16 16 0 0 1 256 88v80.36c74.14 3.41 129.38 30.91 164.35 81.87C449.32 292.44 464 350.9 464 424a16 16 0 0 1-16 16"), fill = Black)
            }
        }
        val UnfoldMore: ImageVector by lazy {
            icon("swap-vertical", 512f, 512f) {
            addPath(pathData = parse("M464 208 352 96 240 208M352 113.13V416M48 304l112 112 112-112M160 398V96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val VerticalAlignBottom: ImageVector by lazy {
            icon("arrow-down", 512f, 512f) {
            addPath(pathData = parse("m112 268 144 144 144-144M256 392V100"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Videocam: ImageVector by lazy {
            icon("videocam", 512f, 512f) {
            addPath(pathData = parse("M464 384.39a32 32 0 0 1-13-2.77 15.8 15.8 0 0 1-2.71-1.54l-82.71-58.22A32 32 0 0 1 352 295.7v-79.4a32 32 0 0 1 13.58-26.16l82.71-58.22a15.8 15.8 0 0 1 2.71-1.54 32 32 0 0 1 45 29.24v192.76a32 32 0 0 1-32 32ZM268 400H84a68.07 68.07 0 0 1-68-68V180a68.07 68.07 0 0 1 68-68h184.48A67.6 67.6 0 0 1 336 179.52V332a68.07 68.07 0 0 1-68 68"), fill = Black)
            }
        }
        val Visibility: ImageVector by lazy {
            icon("eye", 512f, 512f) {
            addPath(pathData = parse("M192,256A64,64,0,1,0,320,256A64,64,0,1,0,192,256Z"), fill = Black)
            addPath(pathData = parse("M490.84 238.6c-26.46-40.92-60.79-75.68-99.27-100.53C349 110.55 302 96 255.66 96c-42.52 0-84.33 12.15-124.27 36.11-40.73 24.43-77.63 60.12-109.68 106.07a31.92 31.92 0 0 0-.64 35.54c26.41 41.33 60.4 76.14 98.28 100.65C162 402 207.9 416 255.66 416c46.71 0 93.81-14.43 136.2-41.72 38.46-24.77 72.72-59.66 99.08-100.92a32.2 32.2 0 0 0-.1-34.76M256 352a96 96 0 1 1 96-96 96.11 96.11 0 0 1-96 96"), fill = Black)
            }
        }
        val VisibilityOff: ImageVector by lazy {
            icon("eye-off", 512f, 512f) {
            addPath(pathData = parse("M432 448a15.92 15.92 0 0 1-11.31-4.69l-352-352a16 16 0 0 1 22.62-22.62l352 352A16 16 0 0 1 432 448M248 315.85l-51.79-51.79a2 2 0 0 0-3.39 1.69 64.11 64.11 0 0 0 53.49 53.49 2 2 0 0 0 1.69-3.39M264 196.15 315.87 248a2 2 0 0 0 3.4-1.69 64.13 64.13 0 0 0-53.55-53.55 2 2 0 0 0-1.72 3.39"), fill = Black)
            addPath(pathData = parse("M491 273.36a32.2 32.2 0 0 0-.1-34.76c-26.46-40.92-60.79-75.68-99.27-100.53C349 110.55 302 96 255.68 96a226.5 226.5 0 0 0-71.82 11.79 4 4 0 0 0-1.56 6.63l47.24 47.24a4 4 0 0 0 3.82 1.05 96 96 0 0 1 116 116 4 4 0 0 0 1.05 3.81l67.95 68a4 4 0 0 0 5.4.24 343.8 343.8 0 0 0 67.24-77.4M256 352a96 96 0 0 1-93.3-118.63 4 4 0 0 0-1.05-3.81l-66.84-66.87a4 4 0 0 0-5.41-.23c-24.39 20.81-47 46.13-67.67 75.72a31.92 31.92 0 0 0-.64 35.54c26.41 41.33 60.39 76.14 98.28 100.65C162.06 402 207.92 416 255.68 416a238.2 238.2 0 0 0 72.64-11.55 4 4 0 0 0 1.61-6.64l-47.47-47.46a4 4 0 0 0-3.81-1.05A96 96 0 0 1 256 352"), fill = Black)
            }
        }
        val Warning: ImageVector by lazy {
            icon("warning", 512f, 512f) {
            addPath(pathData = parse("M449.07 399.08 278.64 82.58c-12.08-22.44-44.26-22.44-56.35 0L51.87 399.08A32 32 0 0 0 80 446.25h340.89a32 32 0 0 0 28.18-47.17m-198.6-1.83a20 20 0 1 1 20-20 20 20 0 0 1-20 20m21.72-201.15-5.74 122a16 16 0 0 1-32 0l-5.74-121.95a21.73 21.73 0 0 1 21.5-22.69h.21a21.74 21.74 0 0 1 21.73 22.7Z"), fill = Black)
            }
        }
        val WbSunny: ImageVector by lazy {
            icon("sunny", 512f, 512f) {
            addPath(pathData = parse("M256 118a22 22 0 0 1-22-22V48a22 22 0 0 1 44 0v48a22 22 0 0 1-22 22M256 486a22 22 0 0 1-22-22v-48a22 22 0 0 1 44 0v48a22 22 0 0 1-22 22M369.14 164.86a22 22 0 0 1-15.56-37.55l33.94-33.94a22 22 0 0 1 31.11 31.11l-33.94 33.94a21.93 21.93 0 0 1-15.55 6.44M108.92 425.08a22 22 0 0 1-15.55-37.56l33.94-33.94a22 22 0 1 1 31.11 31.11l-33.94 33.94a21.94 21.94 0 0 1-15.56 6.45M464 278h-48a22 22 0 0 1 0-44h48a22 22 0 0 1 0 44M96 278H48a22 22 0 0 1 0-44h48a22 22 0 0 1 0 44M403.08 425.08a21.94 21.94 0 0 1-15.56-6.45l-33.94-33.94a22 22 0 0 1 31.11-31.11l33.94 33.94a22 22 0 0 1-15.55 37.56M142.86 164.86a21.9 21.9 0 0 1-15.55-6.44l-33.94-33.94a22 22 0 0 1 31.11-31.11l33.94 33.94a22 22 0 0 1-15.56 37.55M256 358a102 102 0 1 1 102-102 102.12 102.12 0 0 1-102 102"), fill = Black)
            }
        }
        val Wifi: ImageVector by lazy {
            icon("wifi", 512f, 512f) {
            addPath(pathData = parse("M331.295 353.764c.131.181-.091-.13 0 0a46 46 0 0 0-1.039-1.365 64 64 0 0 0-3.618-4.17c-3.112-3.302-7.69-7.537-13.87-11.725C300.287 328.047 281.56 320 256 320s-44.287 8.047-56.768 16.504c-6.18 4.188-10.758 8.423-13.87 11.725a64 64 0 0 0-3.618 4.17c.264-.361-.43.544 0 0l-1.586 2.142a16 16 0 0 0 2.135 20.463l62.586 60.5c6.202 5.995 16.039 5.995 22.241 0l62.587-60.5a16 16 0 0 0 2.136-20.463z"), fill = Black, pathFillType = PathFillType.EvenOdd)
            addPath(pathData = parse("M421.086 269.862c-.135-.218-.596-.966-.812-1.3a72 72 0 0 0-1.81-2.639c-1.552-2.163-3.813-5.096-6.861-8.536-6.099-6.88-15.362-15.802-28.417-24.637C356.915 214.969 315.967 198 256 198s-100.915 16.969-127.186 34.75c-13.055 8.835-22.318 17.757-28.417 24.637-3.049 3.44-5.31 6.373-6.861 8.536a71 71 0 0 0-1.81 2.639q-.324.502-.527.829l-.285.471a16 16 0 0 0 2.678 19.664l35.31 34a16 16 0 0 0 23.007-.84l.195-.209c.207-.219.565-.591 1.074-1.096a93 93 0 0 1 4.831-4.436c4.402-3.785 11.093-8.947 19.955-14.141C195.658 292.436 221.893 282 256 282s60.342 10.436 78.036 20.804c8.862 5.194 15.553 10.356 19.955 14.141a93 93 0 0 1 4.831 4.436 49 49 0 0 1 1.269 1.305l-.005-.006-.013-.015m0 0 .026.029a16.001 16.001 0 0 0 22.999.832l35.31-34a16 16 0 0 0 2.678-19.664"), fill = Black, pathFillType = PathFillType.EvenOdd)
            addPath(pathData = parse("M507.974 181.264c.343.459 1.181 1.629 1.181 1.629a16 16 0 0 1-2.029 20.606l-36.69 35.5a16 16 0 0 1-23.345-1.17l-.003-.003-.085-.099q-.138-.16-.482-.548a108 108 0 0 0-2.197-2.379c-2.009-2.116-5.095-5.229-9.229-9.01-8.275-7.569-20.69-17.764-36.997-27.981C365.499 177.384 317.58 157 256 157s-109.499 20.384-142.098 40.809c-16.307 10.217-28.722 20.412-36.997 27.981-4.133 3.781-7.22 6.894-9.229 9.01a109 109 0 0 0-2.197 2.379q-.345.388-.482.548l-.047.054-.03.034-.004.006-.004.005-.004.004a16 16 0 0 1-23.344 1.169l-36.69-35.5a16 16 0 0 1-2.03-20.606l.011-.016.013-.017.03-.043.079-.113.24-.337q.295-.413.809-1.103c.686-.92 1.667-2.199 2.949-3.786 2.563-3.174 6.335-7.585 11.367-12.818 10.057-10.46 25.185-24.241 45.783-37.973C105.437 99.146 168.48 72 256 72s150.563 27.146 191.875 54.687c20.598 13.732 35.726 27.513 45.783 37.973 5.032 5.233 8.804 9.644 11.367 12.818a125 125 0 0 1 2.949 3.786"), fill = Black)
            }
        }
    }

    object Outlined {
        val AccountBalanceWallet: ImageVector by lazy {
            icon("wallet-outline", 512f, 512f) {
            addPath(pathData = parse("M96,144H416A48,48,0,0,1,464,192V384A48,48,0,0,1,416,432H96A48,48,0,0,1,48,384V192A48,48,0,0,1,96,144Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M411.36 144v-30A50 50 0 0 0 352 64.9L88.64 109.85A50 50 0 0 0 48 159v49"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M368 320a32 32 0 1 1 32-32 32 32 0 0 1-32 32"), fill = Black)
            }
        }
        val AccountCircle: ImageVector by lazy {
            icon("person-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M258.9 48C141.92 46.42 46.42 141.92 48 258.9c1.56 112.19 92.91 203.54 205.1 205.1 117 1.6 212.48-93.9 210.88-210.88C462.44 140.91 371.09 49.56 258.9 48m126.42 327.25a4 4 0 0 1-6.14-.32 124.3 124.3 0 0 0-32.35-29.59C321.37 329 289.11 320 256 320s-65.37 9-90.83 25.34a124.2 124.2 0 0 0-32.35 29.58 4 4 0 0 1-6.14.32A175.32 175.32 0 0 1 80 259c-1.63-97.31 78.22-178.76 175.57-179S432 158.81 432 256a175.32 175.32 0 0 1-46.68 119.25"), fill = Black)
            addPath(pathData = parse("M256 144c-19.72 0-37.55 7.39-50.22 20.82s-19 32-17.57 51.93C191.11 256 221.52 288 256 288s64.83-32 67.79-71.24c1.48-19.74-4.8-38.14-17.68-51.82C293.39 151.44 275.59 144 256 144"), fill = Black)
            }
        }
        val Add: ImageVector by lazy {
            icon("add-outline", 512f, 512f) {
            addPath(pathData = parse("M256 112v288M400 256H112"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Apartment: ImageVector by lazy {
            icon("business-outline", 512f, 512f) {
            addPath(pathData = parse("M176 416v64M80 32h192a32 32 0 0 1 32 32v412a4 4 0 0 1-4 4H48h0V64a32 32 0 0 1 32-32M320 192h112a32 32 0 0 1 32 32v256h0-160 0V208a16 16 0 0 1 16-16"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M98.08 431.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M98.08 351.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M98.08 271.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M98.08 191.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M98.08 111.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M178.08 351.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M178.08 271.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M178.08 191.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M178.08 111.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M258.08 431.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M258.08 351.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M258.08 271.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79"), fill = Black)
            group(rotate = -45f, pivotX = 255.99f, pivotY = 175.996f) {
                addPath(pathData = parse("M240.05,176A15.95,16.03,0,1,0,271.95,176A15.95,16.03,0,1,0,240.05,176Z"), fill = Black)
            }
            addPath(pathData = parse("M258.08 111.87a16 16 0 1 1 13.79-13.79 16 16 0 0 1-13.79 13.79M400 400a16 16 0 1 0 16 16 16 16 0 0 0-16-16M400 320a16 16 0 1 0 16 16 16 16 0 0 0-16-16M400 240a16 16 0 1 0 16 16 16 16 0 0 0-16-16M336 400a16 16 0 1 0 16 16 16 16 0 0 0-16-16M336 320a16 16 0 1 0 16 16 16 16 0 0 0-16-16M336 240a16 16 0 1 0 16 16 16 16 0 0 0-16-16"), fill = Black)
            }
        }
        val Article: ImageVector by lazy {
            icon("newspaper-outline", 512f, 512f) {
            addPath(pathData = parse("M368 415.86V72a24.07 24.07 0 0 0-24-24H72a24.07 24.07 0 0 0-24 24v352a40.12 40.12 0 0 0 40 40h328"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M416 464a48 48 0 0 1-48-48V128h72a24 24 0 0 1 24 24v264a48 48 0 0 1-48 48Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M240 128h64M240 192h64M112 256h192M112 320h192M112 384h192"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M176 208h-64a16 16 0 0 1-16-16v-64a16 16 0 0 1 16-16h64a16 16 0 0 1 16 16v64a16 16 0 0 1-16 16"), fill = Black)
            }
        }
        val BarChart: ImageVector by lazy {
            icon("bar-chart-outline", 512f, 512f) {
            addPath(pathData = parse("M32 32v432a16 16 0 0 0 16 16h432"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M116,224H156A20,20,0,0,1,176,244V396A20,20,0,0,1,156,416H116A20,20,0,0,1,96,396V244A20,20,0,0,1,116,224Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M260,176H300A20,20,0,0,1,320,196V396A20,20,0,0,1,300,416H260A20,20,0,0,1,240,396V196A20,20,0,0,1,260,176Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M403.64,112H443.64A20,20,0,0,1,463.64,132V396A20,20,0,0,1,443.64,416H403.64A20,20,0,0,1,383.64,396V132A20,20,0,0,1,403.64,112Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val CalendarMonth: ImageVector by lazy {
            icon("calendar-outline", 512f, 512f) {
            addPath(pathData = parse("M96,80H416A48,48,0,0,1,464,128V416A48,48,0,0,1,416,464H96A48,48,0,0,1,48,416V128A48,48,0,0,1,96,80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M272,232A24,24,0,1,0,320,232A24,24,0,1,0,272,232Z"), fill = Black)
            addPath(pathData = parse("M352,232A24,24,0,1,0,400,232A24,24,0,1,0,352,232Z"), fill = Black)
            addPath(pathData = parse("M272,312A24,24,0,1,0,320,312A24,24,0,1,0,272,312Z"), fill = Black)
            addPath(pathData = parse("M352,312A24,24,0,1,0,400,312A24,24,0,1,0,352,312Z"), fill = Black)
            addPath(pathData = parse("M112,312A24,24,0,1,0,160,312A24,24,0,1,0,112,312Z"), fill = Black)
            addPath(pathData = parse("M192,312A24,24,0,1,0,240,312A24,24,0,1,0,192,312Z"), fill = Black)
            addPath(pathData = parse("M112,392A24,24,0,1,0,160,392A24,24,0,1,0,112,392Z"), fill = Black)
            addPath(pathData = parse("M192,392A24,24,0,1,0,240,392A24,24,0,1,0,192,392Z"), fill = Black)
            addPath(pathData = parse("M272,392A24,24,0,1,0,320,392A24,24,0,1,0,272,392Z"), fill = Black)
            addPath(pathData = parse("M128 48v32M384 48v32"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M464 160H48"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Cancel: ImageVector by lazy {
            icon("close-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M320 320 192 192M192 320l128-128"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val CheckCircle: ImageVector by lazy {
            icon("checkmark-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M352 176 217.6 336 160 272"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val ChevronRight: ImageVector by lazy {
            icon("chevron-forward-outline", 512f, 512f) {
            addPath(pathData = parse("m184 112 144 144-144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val CloudDownload: ImageVector by lazy {
            icon("cloud-download-outline", 512f, 512f) {
            addPath(pathData = parse("M320 336h76c55 0 100-21.21 100-75.6s-53-73.47-96-75.6C391.11 99.74 329 48 256 48c-69 0-113.44 45.79-128 91.2-60 5.7-112 35.88-112 98.4S70 336 136 336h56M192 400.1l64 63.9 64-63.9M256 224v224.03"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Contrast: ImageVector by lazy {
            icon("contrast-outline", 512f, 512f) {
            addPath(pathData = parse("M48,256A208,208,0,1,0,464,256A208,208,0,1,0,48,256Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M256 464c-114.88 0-208-93.12-208-208S141.12 48 256 48Z"), fill = Black)
            }
        }
        val DateRange: ImageVector by lazy {
            icon("calendar-outline", 512f, 512f) {
            addPath(pathData = parse("M96,80H416A48,48,0,0,1,464,128V416A48,48,0,0,1,416,464H96A48,48,0,0,1,48,416V128A48,48,0,0,1,96,80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M272,232A24,24,0,1,0,320,232A24,24,0,1,0,272,232Z"), fill = Black)
            addPath(pathData = parse("M352,232A24,24,0,1,0,400,232A24,24,0,1,0,352,232Z"), fill = Black)
            addPath(pathData = parse("M272,312A24,24,0,1,0,320,312A24,24,0,1,0,272,312Z"), fill = Black)
            addPath(pathData = parse("M352,312A24,24,0,1,0,400,312A24,24,0,1,0,352,312Z"), fill = Black)
            addPath(pathData = parse("M112,312A24,24,0,1,0,160,312A24,24,0,1,0,112,312Z"), fill = Black)
            addPath(pathData = parse("M192,312A24,24,0,1,0,240,312A24,24,0,1,0,192,312Z"), fill = Black)
            addPath(pathData = parse("M112,392A24,24,0,1,0,160,392A24,24,0,1,0,112,392Z"), fill = Black)
            addPath(pathData = parse("M192,392A24,24,0,1,0,240,392A24,24,0,1,0,192,392Z"), fill = Black)
            addPath(pathData = parse("M272,392A24,24,0,1,0,320,392A24,24,0,1,0,272,392Z"), fill = Black)
            addPath(pathData = parse("M128 48v32M384 48v32"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M464 160H48"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Description: ImageVector by lazy {
            icon("document-text-outline", 512f, 512f) {
            addPath(pathData = parse("M416 221.25V416a48 48 0 0 1-48 48H144a48 48 0 0 1-48-48V96a48 48 0 0 1 48-48h98.75a32 32 0 0 1 22.62 9.37l141.26 141.26a32 32 0 0 1 9.37 22.62Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M256 56v120a32 32 0 0 0 32 32h120M176 288h160M176 368h160"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val EditNote: ImageVector by lazy {
            icon("create-outline", 512f, 512f) {
            addPath(pathData = parse("M384 224v184a40 40 0 0 1-40 40H104a40 40 0 0 1-40-40V168a40 40 0 0 1 40-40h167.48"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M459.94 53.25a16.06 16.06 0 0 0-23.22-.56L424.35 65a8 8 0 0 0 0 11.31l11.34 11.32a8 8 0 0 0 11.34 0l12.06-12c6.1-6.09 6.67-16.01.85-22.38M399.34 90 218.82 270.2a9 9 0 0 0-2.31 3.93L208.16 299a3.91 3.91 0 0 0 4.86 4.86l24.85-8.35a9 9 0 0 0 3.93-2.31L422 112.66a9 9 0 0 0 0-12.66l-9.95-10a9 9 0 0 0-12.71 0"), fill = Black)
            }
        }
        val EventAvailable: ImageVector by lazy {
            icon("calendar-clear-outline", 512f, 512f) {
            addPath(pathData = parse("M96,80H416A48,48,0,0,1,464,128V416A48,48,0,0,1,416,464H96A48,48,0,0,1,48,416V128A48,48,0,0,1,96,80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M128 48v32M384 48v32M464 160H48"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val EventNote: ImageVector by lazy {
            icon("calendar-outline", 512f, 512f) {
            addPath(pathData = parse("M96,80H416A48,48,0,0,1,464,128V416A48,48,0,0,1,416,464H96A48,48,0,0,1,48,416V128A48,48,0,0,1,96,80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M272,232A24,24,0,1,0,320,232A24,24,0,1,0,272,232Z"), fill = Black)
            addPath(pathData = parse("M352,232A24,24,0,1,0,400,232A24,24,0,1,0,352,232Z"), fill = Black)
            addPath(pathData = parse("M272,312A24,24,0,1,0,320,312A24,24,0,1,0,272,312Z"), fill = Black)
            addPath(pathData = parse("M352,312A24,24,0,1,0,400,312A24,24,0,1,0,352,312Z"), fill = Black)
            addPath(pathData = parse("M112,312A24,24,0,1,0,160,312A24,24,0,1,0,112,312Z"), fill = Black)
            addPath(pathData = parse("M192,312A24,24,0,1,0,240,312A24,24,0,1,0,192,312Z"), fill = Black)
            addPath(pathData = parse("M112,392A24,24,0,1,0,160,392A24,24,0,1,0,112,392Z"), fill = Black)
            addPath(pathData = parse("M192,392A24,24,0,1,0,240,392A24,24,0,1,0,192,392Z"), fill = Black)
            addPath(pathData = parse("M272,392A24,24,0,1,0,320,392A24,24,0,1,0,272,392Z"), fill = Black)
            addPath(pathData = parse("M128 48v32M384 48v32"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M464 160H48"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val FilterList: ImageVector by lazy {
            icon("filter-outline", 512f, 512f) {
            addPath(pathData = parse("M32 144h448M112 256h288M208 368h96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Folder: ImageVector by lazy {
            icon("folder-outline", 512f, 512f) {
            addPath(pathData = parse("M440 432H72a40 40 0 0 1-40-40V120a40 40 0 0 1 40-40h75.89a40 40 0 0 1 22.19 6.72l27.84 18.56a40 40 0 0 0 22.19 6.72H440a40 40 0 0 1 40 40v240a40 40 0 0 1-40 40M32 192h448"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Forum: ImageVector by lazy {
            icon("chatbubbles-outline", 512f, 512f) {
            addPath(pathData = parse("M431 320.6c-1-3.6 1.2-8.6 3.3-12.2a34 34 0 0 1 2.1-3.1A162 162 0 0 0 464 215c.3-92.2-77.5-167-173.7-167-83.9 0-153.9 57.1-170.3 132.9a160.7 160.7 0 0 0-3.7 34.2c0 92.3 74.8 169.1 171 169.1 15.3 0 35.9-4.6 47.2-7.7s22.5-7.2 25.4-8.3a26.4 26.4 0 0 1 9.3-1.7 26 26 0 0 1 10.1 2l56.7 20.1a13.5 13.5 0 0 0 3.9 1 8 8 0 0 0 8-8 13 13 0 0 0-.5-2.7Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("M66.46 232a146.23 146.23 0 0 0 6.39 152.67c2.31 3.49 3.61 6.19 3.21 8s-11.93 61.87-11.93 61.87a8 8 0 0 0 2.71 7.68A8.17 8.17 0 0 0 72 464a7.3 7.3 0 0 0 2.91-.6l56.21-22a15.7 15.7 0 0 1 12 .2c18.94 7.38 39.88 12 60.83 12A159.2 159.2 0 0 0 284 432.11"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
        val GridView: ImageVector by lazy {
            icon("grid-outline", 512f, 512f) {
            addPath(pathData = parse("M68,48H204A20,20,0,0,1,224,68V204A20,20,0,0,1,204,224H68A20,20,0,0,1,48,204V68A20,20,0,0,1,68,48Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M308,48H444A20,20,0,0,1,464,68V204A20,20,0,0,1,444,224H308A20,20,0,0,1,288,204V68A20,20,0,0,1,308,48Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M68,288H204A20,20,0,0,1,224,308V444A20,20,0,0,1,204,464H68A20,20,0,0,1,48,444V308A20,20,0,0,1,68,288Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M308,288H444A20,20,0,0,1,464,308V444A20,20,0,0,1,444,464H308A20,20,0,0,1,288,444V308A20,20,0,0,1,308,288Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Groups: ImageVector by lazy {
            icon("people-outline", 512f, 512f) {
            addPath(pathData = parse("M402 168c-2.93 40.67-33.1 72-66 72s-63.12-31.32-66-72c-3-42.31 26.37-72 66-72s69 30.46 66 72"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M336 304c-65.17 0-127.84 32.37-143.54 95.41-2.08 8.34 3.15 16.59 11.72 16.59h263.65c8.57 0 13.77-8.25 11.72-16.59C463.85 335.36 401.18 304 336 304Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M200 185.94c-2.34 32.48-26.72 58.06-53 58.06s-50.7-25.57-53-58.06C91.61 152.15 115.34 128 147 128s55.39 24.77 53 57.94"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M206 306c-18.05-8.27-37.93-11.45-59-11.45-52 0-102.1 25.85-114.65 76.2-1.65 6.66 2.53 13.25 9.37 13.25H154"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
        val HelpOutline: ImageVector by lazy {
            icon("help-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M256 80a176 176 0 1 0 176 176A176 176 0 0 0 256 80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M200 202.29s.84-17.5 19.57-32.57C230.68 160.77 244 158.18 256 158c10.93-.14 20.69 1.67 26.53 4.45 10 4.76 29.47 16.38 29.47 41.09 0 26-17 37.81-36.37 50.8S251 281.43 251 296"), stroke = Black, strokeLineWidth = 28f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("M230,348A20,20,0,1,0,270,348A20,20,0,1,0,230,348Z"), fill = Black)
            }
        }
        val Image: ImageVector by lazy {
            icon("image-outline", 512f, 512f) {
            addPath(pathData = parse("M96,80H416A48,48,0,0,1,464,128V384A48,48,0,0,1,416,432H96A48,48,0,0,1,48,384V128A48,48,0,0,1,96,80Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M304,176A32,32,0,1,0,368,176A32,32,0,1,0,304,176Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("m304 335.79-90.66-90.49a32 32 0 0 0-43.87-1.3L48 352M224 432l123.34-123.34a32 32 0 0 1 43.11-2L464 368"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Info: ImageVector by lazy {
            icon("information-circle-outline", 512f, 512f) {
            addPath(pathData = parse("M248 64C146.39 64 64 146.39 64 248s82.39 184 184 184 184-82.39 184-184S349.61 64 248 64Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M220 220h32v116"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M208 340h88"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("M248 130a26 26 0 1 0 26 26 26 26 0 0 0-26-26"), fill = Black)
            }
        }
        val LibraryBooks: ImageVector by lazy {
            icon("library-outline", 512f, 512f) {
            addPath(pathData = parse("M48,96H80A16,16,0,0,1,96,112V448A16,16,0,0,1,80,464H48A16,16,0,0,1,32,448V112A16,16,0,0,1,48,96Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M112 224h128M112 400h128"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M128,160H224A16,16,0,0,1,240,176V448A16,16,0,0,1,224,464H128A16,16,0,0,1,112,448V176A16,16,0,0,1,128,160Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M272,48H336A16,16,0,0,1,352,64V448A16,16,0,0,1,336,464H272A16,16,0,0,1,256,448V64A16,16,0,0,1,272,48Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("m422.46 96.11-40.4 4.25c-11.12 1.17-19.18 11.57-17.93 23.1l34.92 321.59c1.26 11.53 11.37 20 22.49 18.84l40.4-4.25c11.12-1.17 19.18-11.57 17.93-23.1L445 115c-1.31-11.58-11.42-20.06-22.54-18.89Z"), stroke = Black, strokeLineWidth = 32f, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Link: ImageVector by lazy {
            icon("link-outline", 512f, 512f) {
            addPath(pathData = parse("M208 352h-64a96 96 0 0 1 0-192h64M304 160h64a96 96 0 0 1 0 192h-64M163.29 256h187.42"), stroke = Black, strokeLineWidth = 36f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val LocationOn: ImageVector by lazy {
            icon("location-outline", 512f, 512f) {
            addPath(pathData = parse("M256 48c-79.5 0-144 61.39-144 137 0 87 96 224.87 131.25 272.49a15.77 15.77 0 0 0 25.5 0C304 409.89 400 272.07 400 185c0-75.61-64.5-137-144-137"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M208,192A48,48,0,1,0,304,192A48,48,0,1,0,208,192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Palette: ImageVector by lazy {
            icon("color-palette-outline", 512f, 512f) {
            addPath(pathData = parse("M430.11 347.9c-6.6-6.1-16.3-7.6-24.6-9-11.5-1.9-15.9-4-22.6-10-14.3-12.7-14.3-31.1 0-43.8l30.3-26.9c46.4-41 46.4-108.2 0-149.2-34.2-30.1-80.1-45-127.8-45-55.7 0-113.9 20.3-158.8 60.1-83.5 73.8-83.5 194.7 0 268.5 41.5 36.7 97.5 55 152.9 55.4h1.7c55.4 0 110-17.9 148.8-52.4 14.4-12.7 11.99-36.6.1-47.7Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M112,208A32,32,0,1,0,176,208A32,32,0,1,0,112,208Z"), fill = Black)
            addPath(pathData = parse("M120,311A32,32,0,1,0,184,311A32,32,0,1,0,120,311Z"), fill = Black)
            addPath(pathData = parse("M192,144A32,32,0,1,0,256,144A32,32,0,1,0,192,144Z"), fill = Black)
            addPath(pathData = parse("M208,367A48,48,0,1,0,304,367A48,48,0,1,0,208,367Z"), fill = Black)
            addPath(pathData = parse("M296,144A32,32,0,1,0,360,144A32,32,0,1,0,296,144Z"), fill = Black)
            }
        }
        val RadioButtonUnchecked: ImageVector by lazy {
            icon("radio-button-off-outline", 512f, 512f) {
            addPath(pathData = parse("M448 256c0-106-86-192-192-192S64 150 64 256s86 192 192 192 192-86 192-192Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            }
        }
        val Refresh: ImageVector by lazy {
            icon("refresh-outline", 512f, 512f) {
            addPath(pathData = parse("M320 146s24.36-12-64-12a160 160 0 1 0 160 160"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("m256 58 80 80-80 80"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Schedule: ImageVector by lazy {
            icon("time-outline", 512f, 512f) {
            addPath(pathData = parse("M256 64C150 64 64 150 64 256s86 192 192 192 192-86 192-192S362 64 256 64Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            addPath(pathData = parse("M256 128v144h96"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val School: ImageVector by lazy {
            icon("school-outline", 512f, 512f) {
            addPath(pathData = parse("M32 192 256 64l224 128-224 128z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M112 240v128l144 80 144-80V240M480 368V192M256 320v128"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Share: ImageVector by lazy {
            icon("share-social-outline", 512f, 512f) {
            addPath(pathData = parse("M80,256A48,48,0,1,0,176,256A48,48,0,1,0,80,256Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M336,112A48,48,0,1,0,432,112A48,48,0,1,0,336,112Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M336,400A48,48,0,1,0,432,400A48,48,0,1,0,336,400Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("m169.83 279.53 172.34 96.94M342.17 135.53l-172.34 96.94"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Storage: ImageVector by lazy {
            icon("server-outline", 512f, 512f) {
            addPath(pathData = parse("M80,112A176,80,0,1,0,432,112A176,80,0,1,0,80,112Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M432 112v288c0 44.183-78.798 80-176 80S80 444.183 80 400V112"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M432 256c0 44.183-78.798 80-176 80S80 300.183 80 256"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Sync: ImageVector by lazy {
            icon("sync-outline", 512f, 512f) {
            addPath(pathData = parse("M434.67 285.59v-29.8c0-98.73-80.24-178.79-179.2-178.79a179 179 0 0 0-140.14 67.36m-38.53 82v29.8C76.8 355 157 435 256 435a180.45 180.45 0 0 0 140-66.92"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("m32 256 44-44 46 44M480 256l-44 44-46-44"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Tune: ImageVector by lazy {
            icon("options-outline", 512f, 512f) {
            addPath(pathData = parse("M368 128h80M64 128h240M368 384h80M64 384h240M208 256h240M64 256h80"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M304,128A32,32,0,1,0,368,128A32,32,0,1,0,304,128Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M144,256A32,32,0,1,0,208,256A32,32,0,1,0,144,256Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M304,384A32,32,0,1,0,368,384A32,32,0,1,0,304,384Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }
        val Videocam: ImageVector by lazy {
            icon("videocam-outline", 512f, 512f) {
            addPath(pathData = parse("M374.79 308.78 457.5 367a16 16 0 0 0 22.5-14.62V159.62A16 16 0 0 0 457.5 145l-82.71 58.22A16 16 0 0 0 368 216.3v79.4a16 16 0 0 0 6.79 13.08"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M268 384H84a52.15 52.15 0 0 1-52-52V180a52.15 52.15 0 0 1 52-52h184.48A51.68 51.68 0 0 1 320 179.52V332a52.15 52.15 0 0 1-52 52Z"), stroke = Black, strokeLineWidth = 32f, strokeLineMiter = 10f)
            }
        }
        val WarningAmber: ImageVector by lazy {
            icon("warning-outline", 512f, 512f) {
            addPath(pathData = parse("M85.57 446.25h340.86a32 32 0 0 0 28.17-47.17L284.18 82.58c-12.09-22.44-44.27-22.44-56.36 0L57.4 399.08a32 32 0 0 0 28.17 47.17"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("m250.26 195.39 5.74 122 5.73-121.95a5.74 5.74 0 0 0-5.79-6h0a5.74 5.74 0 0 0-5.68 5.95"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M256 397.25a20 20 0 1 1 20-20 20 20 0 0 1-20 20"), fill = Black)
            }
        }
        val WbSunny: ImageVector by lazy {
            icon("sunny-outline", 512f, 512f) {
            addPath(pathData = parse("M256 48v48M256 416v48M403.08 108.92l-33.94 33.94M142.86 369.14l-33.94 33.94M464 256h-48M96 256H48M403.08 403.08l-33.94-33.94M142.86 142.86l-33.94-33.94"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            addPath(pathData = parse("M176,256A80,80,0,1,0,336,256A80,80,0,1,0,176,256Z"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
        val WifiOff: ImageVector by lazy {
            icon("cloud-offline-outline", 512f, 512f) {
            addPath(pathData = parse("M93.72 183.25C49.49 198.05 16 233.1 16 288c0 66 54 112 120 112h184.37M467.82 377.74C485.24 363.3 496 341.61 496 312c0-59.82-53-85.76-96-88-8.89-89.54-71-144-144-144-26.16 0-48.79 6.93-67.6 18.14"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            addPath(pathData = parse("M448 448 64 64"), stroke = Black, strokeLineWidth = 32f, strokeLineCap = StrokeCap.Round, strokeLineMiter = 10f)
            }
        }
    }

    object AutoMirrored {
        object Filled {
            val ArrowBack: ImageVector by lazy {
                icon("arrow-back", 512f, 512f) {
                addPath(pathData = parse("M244 400 100 256l144-144M120 256h292"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                }
        }
            val ArrowForward: ImageVector by lazy {
                icon("arrow-forward", 512f, 512f) {
                addPath(pathData = parse("m268 112 144 144-144 144M392 256H100"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                }
        }
            val KeyboardArrowLeft: ImageVector by lazy {
                icon("chevron-back", 512f, 512f) {
                addPath(pathData = parse("M328 112 184 256l144 144"), stroke = Black, strokeLineWidth = 48f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                }
        }
        }
    }
}
