package dev.folia.player.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.folia.domain.login.LoginController
import dev.folia.domain.login.LoginSession
import dev.folia.domain.login.ProviderAccount
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 登录窗口的 ViewModel：只转发控制器，界面不碰请求。 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val controller: LoginController,
) : ViewModel() {

    val accounts: StateFlow<List<ProviderAccount>> = controller.accounts
    val session: StateFlow<LoginSession?> = controller.session
    val activeProviderId: StateFlow<String?> = controller.activeProviderId

    init {
        viewModelScope.launch { controller.hydrate() }
    }

    fun start(providerId: String) = viewModelScope.launch { controller.startLogin(providerId) }

    fun submit(providerId: String, values: Map<String, String>) =
        viewModelScope.launch { controller.submitForm(providerId, values) }

    fun logout(providerId: String) = viewModelScope.launch { controller.logout(providerId) }

    fun switchTo(providerId: String) = viewModelScope.launch { controller.switchTo(providerId) }

    fun close() = controller.closeLogin()

    /** 平台这一行的静态信息（名字、颜色、登录方式、表单字段）。 */
    fun providerOf(id: String) = controller.providers.firstOrNull { it.id == id }

    fun providers() = controller.providers
}