package com.deadshot.ai.core.device

internal data class ScreenOcrModelSpec(
    val language: String,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val maximumBytes: Long
)

/** Pinned fast LSTM data from the official tesseract-ocr/tessdata_fast repository. */
internal object ScreenOcrModelCatalog {
    const val REVISION = "87416418657359cb625c412a48b6e1d6d41c29bd"
    val models = listOf(
        ScreenOcrModelSpec(
            "ben",
            "ben.traineddata",
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$REVISION/ben.traineddata",
            "31163084c279aaebd376216f0c3d5c17ad4b5fee8db49dae79c20000b5de5964",
            1_500_000L
        ),
        ScreenOcrModelSpec(
            "eng",
            "eng.traineddata",
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$REVISION/eng.traineddata",
            "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
            6_000_000L
        )
    )
}
