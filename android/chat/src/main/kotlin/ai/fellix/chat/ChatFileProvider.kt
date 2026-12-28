package ai.fellix.chat

import androidx.core.content.FileProvider

/** A class of our own, so its authority never meets a FileProvider the app declares. */
internal class ChatFileProvider : FileProvider()
