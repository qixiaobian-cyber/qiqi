package com.qiqi.agent.ui

internal class ChatScrollAnchor(messages: List<UiMessage>) {
    private var lastMessageId = messages.lastOrNull()?.id
    private var lastUserId = messages.lastOrNull { it.role == UiMessage.Role.USER }?.id
    var following: Boolean = true
        private set

    fun onScroll(isScrollInProgress: Boolean, canScrollBackward: Boolean) {
        if (isScrollInProgress || !canScrollBackward) following = !canScrollBackward
    }

    fun onMessagesChanged(messages: List<UiMessage>): Boolean {
        val messageId = messages.lastOrNull()?.id
        val userId = messages.lastOrNull { it.role == UiMessage.Role.USER }?.id
        val newUserMessage = userId != null && userId != lastUserId
        val newLastMessage = messageId != null && messageId != lastMessageId
        lastMessageId = messageId
        lastUserId = userId
        if (newUserMessage) following = true
        return newUserMessage || (following && newLastMessage)
    }

    fun follow() {
        following = true
    }

    fun pause() {
        following = false
    }
}
