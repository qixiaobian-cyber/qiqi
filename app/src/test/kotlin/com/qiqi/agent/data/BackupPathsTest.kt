package com.qiqi.agent.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPathsTest {

    @Test
    fun `允许备份里的正常路径`() {
        assertTrue(BackupPaths.allowed("sessions/abc.json"))
        assertTrue(BackupPaths.allowed("bots/qiqi/MEMORY.md"))
        assertTrue(BackupPaths.allowed("memory-engine/conv-s1.json"))
        assertTrue(BackupPaths.allowed("workspace/note.md"))
        assertTrue(BackupPaths.allowed("bots.json"))
        assertTrue(BackupPaths.allowed("groups.json"))
        assertTrue(BackupPaths.allowed("favorites.json"))
        assertTrue(BackupPaths.allowed("profile.json"))
        assertTrue(BackupPaths.allowed("bot-avatars/qiqi.jpg"))
        assertTrue(BackupPaths.allowed("profile/avatar.jpg"))
    }

    @Test
    fun `拒绝路径穿越`() {
        assertFalse(BackupPaths.allowed("sessions/../shared_prefs/x.xml"))
        assertFalse(BackupPaths.allowed("../etc/passwd"))
        assertFalse(BackupPaths.allowed("workspace/../../secret"))
    }

    @Test
    fun `拒绝绝对路径与其它目录`() {
        assertFalse(BackupPaths.allowed("/data/data/com.qiqi.agent/files/x"))
        assertFalse(BackupPaths.allowed("shared_prefs/qiqi_general.xml"))
        assertFalse(BackupPaths.allowed("history.db"))
        assertFalse(BackupPaths.allowed("manifest.json"))
    }
}
