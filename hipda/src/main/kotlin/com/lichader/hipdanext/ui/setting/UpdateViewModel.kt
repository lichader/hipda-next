package com.lichader.hipdanext.ui.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateChecker
import com.lichader.hipdanext.data.update.UpdateSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The settings screen's 检查更新: one check at a time, its result delivered once. */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checker: UpdateChecker,
    private val settings: UpdateSettings,
) : ViewModel() {

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _results = Channel<UpdateCheck>(Channel.BUFFERED)
    val results: Flow<UpdateCheck> = _results.receiveAsFlow()

    fun check() {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            try {
                val result = checker.check(settings.channel)
                if (result !is UpdateCheck.Unavailable) settings.lastCheckMillis = System.currentTimeMillis()
                _results.send(result)
            } finally {
                _checking.value = false
            }
        }
    }
}
