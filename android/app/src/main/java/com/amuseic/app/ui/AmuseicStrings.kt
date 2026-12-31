package com.amuseic.app.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

@Composable
fun amuseicString(@StringRes id: Int, vararg vars: Pair<String, Any>): String {
    var text = stringResource(id)
    for ((k, v) in vars) {
        text = text.replace("@@$k@@", v.toString())
    }
    return text
}
