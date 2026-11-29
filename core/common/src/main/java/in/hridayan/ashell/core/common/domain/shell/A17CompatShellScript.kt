package `in`.hridayan.ashell.core.common.domain.shell

object A17CompatShellScript {

    fun wrapIfNeeded(script: String, classpath: String): String {
        if (!UninstallCommandParser.mayInvokeUninstall(script)) return script
        return wrapScript(script, classpath)
    }

    fun wrapScript(script: String, classpath: String): String {
        val escapedClasspath = singleQuote(classpath)
        return buildString {
            append("__ashell_try_uninst() {\n")
            append("  CLASSPATH=").append(escapedClasspath)
                .append(" /system/bin/app_process /system/bin ")
                .append(ShellCompatConstants.PM_HELPER_MAIN_CLASS)
                .append(" \"\$@\"\n")
            append("}\n")
            append(buildShim("pm", "[ \"\$1\" != \"uninstall\" ]", shiftCount = 1))
            append(buildShim("cmd", "[ \"\$1\" != \"package\" ] || [ \"\$2\" != \"uninstall\" ]", shiftCount = 2))
            append(script)
        }
    }

    private fun buildShim(commandName: String, passThroughCheck: String, shiftCount: Int): String = buildString {
        append(commandName).append("() {\n")
        append("  if ").append(passThroughCheck).append("; then\n")
        append("    command ").append(commandName).append(" \"\$@\"\n")
        append("    return \$?\n")
        append("  fi\n")
        append("  local __out __rc\n")
        append("  __out=\$(command ").append(commandName).append(" \"\$@\" 2>&1)\n")
        append("  __rc=\$?\n")
        append("  case \"\$__out\" in\n")
        append("    *\"").append(ShellCompatConstants.ANDROID17_SYSTEM_UNINSTALL_BLOCK).append("\"*)\n")
        append("      shift ").append(shiftCount).append('\n')
        append("      __ashell_try_uninst \"\$@\"\n")
        append("      return \$?\n")
        append("      ;;\n")
        append("  esac\n")
        append("  if [ -n \"\$__out\" ]; then\n")
        append("    printf '%s\\n' \"\$__out\"\n")
        append("  fi\n")
        append("  return \$__rc\n")
        append("}\n")
    }

    fun singleQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"
}
