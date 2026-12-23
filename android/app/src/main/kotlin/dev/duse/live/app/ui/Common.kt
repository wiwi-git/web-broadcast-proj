package dev.duse.live.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.duse.live.app.AppContainer
import dev.duse.live.app.Entry
import dev.duse.live.app.R
import dev.duse.live.app.WindowController
import dev.duse.live.controllers.Loadable
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer가 없다") }
val LocalWindow = staticCompositionLocalOf<WindowController> { error("WindowController가 없다") }
val LocalEntry = staticCompositionLocalOf<Entry> { error("Entry가 없다") }

/** 이 화면이 스택에 있는 동안 갖고 있을 것(Controller). 위에 다른 화면이 열려도 남는다 */
@Composable
inline fun <reified T : Any> retained(noinline make: () -> T): T = LocalEntry.current.retain(T::class.java.name, make)

/** 버튼이 시작하는 일. 화면이 사라져도 끝까지 한다 */
@Composable
fun rememberAct(): (suspend CoroutineScope.() -> Unit) -> Unit {
    val scope = LocalContainer.current.scope
    return remember(scope) { { work -> scope.launch(block = work) } }
}

/** 화면이 보이는 동안 하는 일. 앱을 나가면 멈추고 돌아오면 다시 시작한다 */
@Composable
fun WhileVisible(vararg keys: Any?, work: suspend CoroutineScope.() -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(work)
    LaunchedEffect(owner, *keys) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { latest() } }
}

/** 1초마다 바뀌는 지금 시각 (방송 시간) */
@Composable
fun rememberNow(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(1000)
            value = Instant.now()
        }
    }
    return now
}

/** 목록을 끌면 키보드가 내려간다 */
fun Modifier.hidesKeyboardOnScroll(): Modifier = composed {
    val focus = LocalFocusManager.current
    nestedScroll(remember(focus) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) focus.clearFocus()
                return Offset.Zero
            }
        }
    })
}

fun Context.openInBrowser(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        // 브라우저가 없는 기기
    }
}

fun Context.shareLink(url: String) {
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))
}

// 화면 틀

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
            navigationIcon = { if (onBack != null) AppIconButton(R.drawable.ic_back, "뒤로", onClick = onBack) },
            actions = actions,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

/** 칸을 채우는 화면. 넓은 화면에서는 줄이 너무 길어지지 않게 가운데로 모은다 */
@Composable
fun FormColumn(bottom: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).widthIn(max = 560.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
        if (bottom != null) Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp)) { bottom() }
    }
}

@Composable
fun LoadingView() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** 보여 줄 것이 없을 때의 안내. 작은 화면에서도 버튼이 가리지 않게 스크롤된다 */
@Composable
fun MessageView(title: String, detail: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, color = DuseColors.muted, textAlign = TextAlign.Center)
        if (action != null) Button(onClick = onAction) { Text(action) }
    }
}

/** 불러오는 중, 실패(다시 시도), 내용 */
@Composable
fun <T> LoadableView(phase: Loadable<T>, failureTitle: String? = null, retry: suspend () -> Unit, content: @Composable (T) -> Unit) {
    val act = rememberAct()
    when (phase) {
        is Loadable.Loading -> LoadingView()
        is Loadable.Failed -> MessageView(
            title = failureTitle ?: phase.message, detail = phase.message.takeIf { failureTitle != null },
            action = "다시 시도", onAction = { act { retry() } },
        )
        is Loadable.Loaded -> content(phase.value)
    }
}

/** 당겨서 새로고침 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(refresh: suspend () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                try {
                    refresh()
                } finally {
                    refreshing = false
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { content() }
}

// 글

@Composable
fun ErrorText(text: String?, modifier: Modifier = Modifier) {
    if (text != null) Text(text, modifier, color = DuseColors.danger, style = MaterialTheme.typography.bodySmall)
}

/** 칸 아래 안내. 오류가 있으면 안내 대신 빨간 오류를 보인다 */
@Composable
fun FieldHint(error: String?, hint: String? = null) {
    when {
        error != null -> ErrorText(error)
        hint != null -> Text(hint, color = DuseColors.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = DuseColors.muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text, Modifier.padding(top = 12.dp), color = DuseColors.muted, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
fun Tag(text: String, color: Color = DuseColors.live, modifier: Modifier = Modifier) {
    Text(
        text, modifier.background(color, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall,
    )
}

// 버튼과 줄

@Composable
fun AppIconButton(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, modifier, enabled) { Icon(painterResource(icon), label) }
}

@Composable
fun WideButton(text: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled,
        colors = if (danger) {
            ButtonDefaults.buttonColors(containerColor = DuseColors.live, contentColor = Color.White)
        } else ButtonDefaults.buttonColors(),
    ) { Text(text, fontWeight = FontWeight.Bold) }
}

@Composable
fun SmallButton(text: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(
        onClick, enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) DuseColors.danger else DuseColors.text),
    ) { Text(text) }
}

@Composable
fun LinkText(text: String, onClick: () -> Unit) {
    TextButton(onClick) { Text(text) }
}

/** 다음 화면으로 가는 한 줄 */
@Composable
fun NavigationRow(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, Modifier.weight(1f), color = if (danger) DuseColors.danger else DuseColors.text)
            if (!danger) Icon(painterResource(R.drawable.ic_chevron), null, tint = DuseColors.muted)
        }
        HorizontalDivider()
    }
}

/** 글을 눌러도 바뀌는 체크 한 줄 */
@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(text, Modifier.weight(1f))
    }
}

// 입력칸

@Composable
fun AppTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    lines: IntRange = 1..1,
    keyboard: KeyboardType = KeyboardType.Text,
    ime: ImeAction = ImeAction.Default,
    autofill: ContentType? = null,
    onIme: (() -> Unit)? = null,
) {
    val secret = keyboard == KeyboardType.Password
    val plain = secret || keyboard == KeyboardType.Email
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().then(
            if (autofill != null) Modifier.semantics { contentType = autofill } else Modifier,
        ),
        enabled = enabled,
        isError = isError,
        label = { Text(label) },
        singleLine = lines.last == 1,
        minLines = lines.first,
        maxLines = lines.last,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard, imeAction = ime, autoCorrectEnabled = if (plain) false else null,
            capitalization = if (plain) KeyboardCapitalization.None else KeyboardCapitalization.Unspecified,
        ),
        keyboardActions = if (onIme == null) KeyboardActions.Default else KeyboardActions { onIme() },
    )
}

// 확인 창과 메뉴

@Composable
fun ConfirmDialog(
    text: String, confirm: String, title: String? = null, dismiss: String = "취소", danger: Boolean = true,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirm, color = if (danger) DuseColors.danger else DuseColors.accent) }
        },
        dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
    )
}

class MenuItem(val text: String, val danger: Boolean = false, val onClick: () -> Unit)

/** ⋯ 버튼과 메뉴. 항목이 없으면 버튼도 없다 */
@Composable
fun OverflowMenu(label: String, items: List<MenuItem>, enabled: Boolean = true) {
    if (items.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        AppIconButton(R.drawable.ic_more, label, enabled = enabled) { open = true }
        AppMenu(open, items) { open = false }
    }
}

@Composable
fun AppMenu(open: Boolean, items: List<MenuItem>, onDismiss: () -> Unit) {
    DropdownMenu(open, onDismiss) {
        items.forEach { item ->
            DropdownMenuItem(
                text = { Text(item.text, color = if (item.danger) DuseColors.danger else DuseColors.text) },
                onClick = {
                    onDismiss()
                    item.onClick()
                },
            )
        }
    }
}

@Composable
fun rememberBrowser(): (String) -> Unit {
    val context = LocalContext.current
    return { context.openInBrowser(it) }
}
