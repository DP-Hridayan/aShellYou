package `in`.hridayan.ashell.shell.common.presentation.viewmodel

import `in`.hridayan.ashell.core.common.domain.repository.OtgRepository
import `in`.hridayan.ashell.core.common.domain.repository.ShellRepository
import `in`.hridayan.ashell.core.common.domain.repository.TcpIpAdbRepository
import `in`.hridayan.ashell.core.common.domain.tools.FindAppPackageTool
import `in`.hridayan.ashell.core.common.domain.usecase.ai.AnalyzeCommandUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.QueryCommandUseCase
import `in`.hridayan.ashell.core.common.domain.usecase.ai.RequireActiveProviderKeyUseCase
import `in`.hridayan.ashell.shell.internetadbshell.data.repository.InternetAdbShellRepository
import javax.inject.Inject

/** Groups shell execution backends injected into [ShellViewModel]. */
data class ShellAdbBackends @Inject constructor(
    val shell: ShellRepository,
    val otg: OtgRepository,
    val wifiAdb: TcpIpAdbRepository,
    val internetAdb: InternetAdbShellRepository
)

/** Groups AI assistant dependencies injected into [ShellViewModel]. */
data class ShellAiTools @Inject constructor(
    val analyzeCommand: AnalyzeCommandUseCase,
    val queryCommand: QueryCommandUseCase,
    val findAppPackage: FindAppPackageTool,
    val requireActiveProviderKey: RequireActiveProviderKeyUseCase
)
