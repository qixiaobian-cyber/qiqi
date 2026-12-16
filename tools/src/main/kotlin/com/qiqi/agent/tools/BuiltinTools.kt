package com.qiqi.agent.tools

import com.qiqi.agent.core.tool.ToolRegistry
import com.qiqi.agent.tools.fs.EditFileTool
import com.qiqi.agent.tools.fs.GrepTool
import com.qiqi.agent.tools.fs.ListDirTool
import com.qiqi.agent.tools.fs.ReadFileTool
import com.qiqi.agent.tools.fs.Sandbox
import com.qiqi.agent.tools.fs.WriteFileTool
import com.qiqi.agent.tools.shell.ShellTool
import com.qiqi.agent.tools.web.WebFetchTool
import java.io.File

/** 内置工具装配。后续新增工具族（设备操控、MCP、日程）都从这里接入。 */
object BuiltinTools {

    fun registry(
        workspace: File,
        /** 用户配置的环境变量，随每条 shell 命令注入。 */
        environment: () -> Map<String, String> = { emptyMap() },
    ): ToolRegistry {
        val sandbox = Sandbox(workspace)
        return ToolRegistry(
            listOf(
                ReadFileTool(sandbox),
                WriteFileTool(sandbox),
                EditFileTool(sandbox),
                ListDirTool(sandbox),
                GrepTool(sandbox),
                ShellTool(sandbox, environment = environment),
                WebFetchTool(),
            )
        )
    }
}
