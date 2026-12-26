package com.example.chinlern

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import java.text.DateFormat
import java.util.Date

internal class AccountSync(private val activity: MainActivity) {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private var cloud: CloudSync? = null
    private var authListener: FirebaseAuth.AuthStateListener? = null
    private var verificationMessage: String? = null
    private var verificationBusy = false
    private var lastVerificationSentAt = 0L
    private var accessRestoreUid: String? = null
    var status = "Синхронизация выключена"
        private set

    val privacy = "Слова, синонимы, тексты и результаты сохраняются на устройстве. Учётная запись необязательна. После подтверждения почты и включения синхронизации наборы, тексты и прогресс также хранятся в Google Firebase и доступны на ваших устройствах под тем же аккаунтом. Разные аккаунты имеют отдельные локальные библиотеки. При удалении приложения неотправленные данные могут быть потеряны. Экспорт JSON сохраняет словарь; результаты в него не входят. Разрешение на синхронизацию не переносится на другие устройства через резервную копию Android.\n\nПри использовании Hanping выбранное слово передаётся этому приложению. Системный голос может использовать интернет, если выбран сетевой голос."

    fun initialProfile(): String? = auth.currentUser?.uid

    fun start() {
        authListener = FirebaseAuth.AuthStateListener { firebase ->
            val nextUid = firebase.currentUser?.uid
            if (nextUid != activity.profileUid) {
                cloud?.close()
                cloud = null
                accessRestoreUid = null
                verificationMessage = null
                lastVerificationSentAt = 0L
                activity.switchAccount(nextUid)
            }
        }.also { auth.addAuthStateListener(it) }
    }

    fun resume() {
        if (auth.currentUser?.isEmailVerified == false) activity.refreshVerification(false)
        else cloud?.sync()
    }

    fun pause() { cloud?.sync() }

    fun close() {
        authListener?.let { auth.removeAuthStateListener(it) }
        cloud?.close()
    }

    fun connect(): Unit = with(activity) {
        cloud?.close(); cloud = null
        status = when {
            !store.syncAccess.enabled -> "Синхронизация выключена — данные сохраняются на устройстве"
            profileUid == null -> "Войдите, чтобы синхронизировать наборы, тексты и прогресс"
            auth.currentUser?.isEmailVerified != true -> "Подтвердите почту, чтобы начать синхронизацию"
            else -> "Ожидание синхронизации…"
        }
        if (!store.syncAccess.hasAccess && profileUid != null && auth.currentUser?.isEmailVerified == true && accessRestoreUid != profileUid) {
            val uid = profileUid!!
            val targetStore = store
            accessRestoreUid = uid
            status = "Проверяем прежний доступ к синхронизации…"
            com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(uid)
                .collection("sync").document("state").get(com.google.firebase.firestore.Source.SERVER)
                .addOnSuccessListener { snapshot ->
                    if (store !== targetStore || profileUid != uid || auth.currentUser?.isEmailVerified != true) return@addOnSuccessListener
                    if (snapshot.exists() && snapshot.getLong("schema") == SyncSnapshot.VERSION.toLong()) {
                        store.syncAccess.rememberPreviousAccess()
                    }
                    connect()
                    if (store.route == "settings") render()
                }.addOnFailureListener {
                    if (store !== targetStore || profileUid != uid) return@addOnFailureListener
                    accessRestoreUid = null
                    status = "Не удалось проверить прежний доступ. Подключитесь к сети и повторите проверку."
                    syncStatusLabel?.text = status
                }
        }
        if (!store.syncAccess.enabled || auth.currentUser?.isEmailVerified != true) return@with
        profileUid?.let { uid ->
            cloud = CloudSync(store, uid, { update ->
                status = update
                syncStatusLabel?.text = update
            }, { _, changed -> if (changed) refreshSyncedContent() })
        }
        Unit
    }

    fun addCard(accountColumn: LinearLayout) = with(activity) {
        val account = card()
        account.add(label("Аккаунт и синхронизация", 21f, ink, true))
        account.add(label(auth.currentUser?.email ?: "Без аккаунта", 16f, jade), 12)
        syncStatusLabel = label(status, 14f, muted)
        account.add(syncStatusLabel!!, 8)
        if (profileUid == null) {
            account.add(label("Ваши локальные наборы и результаты присоединятся к первому аккаунту на этом устройстве.", 14f, muted), 10)
            account.add(button("Войти / создать аккаунт", true) { accountDialog() }, 14)
        } else {
            val verified = auth.currentUser?.isEmailVerified == true
            account.add(label(if (verified) "Почта подтверждена" else "Подтвердите электронную почту по ссылке в письме.", 15f, if (verified) jade else orange), 12)
            verificationMessage?.let { account.add(label(it, 14f, muted), 8) }
            if (!verified) {
                account.add(button("Отправить письмо подтверждения") { sendVerification() }.apply { isEnabled = !verificationBusy }, 10)
                account.add(button("Я подтвердил почту", true) { refreshVerification(true) }.apply { isEnabled = !verificationBusy }, 8)
            }
            if (store.lastSyncedAt > 0) account.add(label("Последняя синхронизация: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(store.lastSyncedAt))}", 13f, muted), 8)
            if (store.syncAccess.enabled) {
                account.add(button("Синхронизировать сейчас", true) { cloud?.sync() }.apply { isEnabled = verified }, 14)
                account.add(button("Выключить синхронизацию") {
                    store.syncAccess.disable(); connect(); render()
                }, 8)
            } else {
                account.add(button("Включить синхронизацию") { unlockSync() }.apply { isEnabled = verified }, 14)
                if (!store.syncAccess.hasAccess) account.add(button("Проверить прежний доступ") { accessRestoreUid = null; connect(); render() }.apply { isEnabled = verified }, 8)
            }
            account.add(button("Выйти из аккаунта") {
                ScrollableDialogBuilder(this).setTitle("Выйти из аккаунта?")
                    .setMessage("Наборы, тексты и прогресс останутся на устройстве. Доступ к синхронизации сохранится для этого аккаунта; повторно вводить пароль доступа не потребуется.")
                    .setPositiveButton("Выйти") { _, _ -> auth.signOut() }.setNegativeButton("Отмена", null).show()
            }, 8)
        }
        account.add(label("Сохраняются текущие наборы и прогресс, без постоянного журнала ответов. Без сети можно продолжать учиться. Если один набор изменился на двух устройствах, сохраняются обе версии. Незавершённый ответ и настройки голоса остаются на устройстве.", 13f, muted), 12)
        account.add(button("Политика конфиденциальности") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://vlligo.github.io/Chinlern/privacy-ru.html")))
            } catch (_: ActivityNotFoundException) {
                toast("Установите браузер, чтобы открыть страницу")
            }
        }, 12)
        account.add(button("Удаление аккаунта и данных") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://vlligo.github.io/Chinlern/privacy-ru.html#account-deletion")))
            } catch (_: ActivityNotFoundException) {
                toast("Для удаления аккаунта и облачных данных напишите на chinlearn@yahoo.com")
            }
        }, 8)
        accountColumn.add(account, 20)
    }

    private fun MainActivity.accountDialog() {
        val box = column().apply { setPadding(dp(24), dp(8), dp(24), dp(8)) }
        val email = field("Электронная почта", "", box).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
        }
        fun passwordField(title: String): TextInputEditText = field(title, "", box).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            (parent.parent as TextInputLayout).endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        }
        val password = passwordField("Пароль")
        val confirmation = passwordField("Повторите пароль")
        val confirmationLayout = confirmation.parent.parent as TextInputLayout
        confirmationLayout.visibility = View.GONE
        var creatingAccount = false
        val result = label("", 13f, muted).apply {
            visibility = View.GONE
            doAfterTextChanged { visibility = if (it.isNullOrEmpty()) View.GONE else View.VISIBLE }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        box.add(result, 10)
        val reset = button("Забыли пароль?") { }
        box.add(reset, 10)
        val dialog = ScrollableDialogBuilder(this).setTitle("Вход в Chinlearn").setView(ScrollView(this).apply { addView(box) }.withDragScrollbar())
            .setPositiveButton("Войти", null).setNeutralButton("Создать аккаунт", null)
            .setNegativeButton("Отмена", null).create()
        dialog.setOnShowListener {
            fun busy(value: Boolean) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = !value
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = !value
                reset.isEnabled = !value
            }
            fun authenticate(create: Boolean) {
                val address = email.text.toString().trim()
                val secret = password.text.toString()
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) { email.error = "Введите электронную почту"; return }
                if (secret.isBlank() || (create && secret.length < 6)) { password.error = "Введите пароль${if (create) " от 6 символов" else ""}"; return }
                if (create && secret != confirmation.text.toString()) { confirmation.error = "Пароли не совпадают"; confirmation.requestFocus(); return }
                confirmation.error = null
                busy(true); result.text = "Подключение…"
                val task = if (create) auth.createUserWithEmailAndPassword(address, secret) else auth.signInWithEmailAndPassword(address, secret)
                task.addOnCompleteListener { completed ->
                    if (completed.isSuccessful && create) {
                        // Send even if registration completes while the Activity is stopped.
                        auth.setLanguageCode("ru")
                        completed.result.user?.sendEmailVerification()?.addOnCompleteListener { sent ->
                            if (!isDestroyed) {
                                verificationMessage = if (sent.isSuccessful) "Письмо отправлено. Откройте ссылку, затем вернитесь в приложение. Проверьте также папку «Спам»."
                                    else "Аккаунт создан, но письмо не отправлено. ${authError(sent.exception)} Повторите отправку в настройках."
                                if (sent.isSuccessful) lastVerificationSentAt = android.os.SystemClock.elapsedRealtime()
                                if (store.route == "settings") render()
                            }
                        }
                    }
                    if (!isDestroyed) {
                        busy(false)
                        if (completed.isSuccessful) { dialog.dismiss(); toast(if (create) "Аккаунт создан. Подтвердите почту." else "Вы вошли в аккаунт") }
                        else result.text = authError(completed.exception)
                    }
                }
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { authenticate(creatingAccount) }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                creatingAccount = !creatingAccount
                confirmation.text?.clear(); confirmation.error = null; password.error = null
                confirmationLayout.visibility = if (creatingAccount) View.VISIBLE else View.GONE
                reset.visibility = if (creatingAccount) View.GONE else View.VISIBLE
                dialog.setTitle(if (creatingAccount) "Создать аккаунт" else "Вход в Chinlearn")
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).text = if (creatingAccount) "Зарегистрироваться" else "Войти"
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).text = if (creatingAccount) "Уже есть аккаунт" else "Создать аккаунт"
                result.text = if (creatingAccount) "Пароль от 6 символов." else ""
            }
            reset.setOnClickListener {
                val address = email.text.toString().trim()
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) { email.error = "Сначала введите электронную почту"; return@setOnClickListener }
                busy(true)
                auth.sendPasswordResetEmail(address).addOnCompleteListener(this) { completed ->
                    busy(false)
                    result.text = if (completed.isSuccessful) "Если аккаунт существует, письмо для восстановления отправлено. Проверьте почту." else authError(completed.exception)
                }
            }
        }
        dialog.show()
    }

    private fun MainActivity.unlockSync() {
        if (auth.currentUser?.isEmailVerified != true) return
        if (store.syncAccess.resume()) { connect(); render(); return }
        val uid = profileUid
        val box = column().apply { setPadding(dp(24), dp(8), dp(24), dp(8)) }
        box.add(label("Введите отдельный пароль доступа к синхронизации. Он отличается от пароля аккаунта.", 14f, muted))
        val password = field("Пароль доступа к синхронизации", "", box).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            (parent.parent as TextInputLayout).endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        }
        val dialog = ScrollableDialogBuilder(this).setTitle("Включить синхронизацию")
            .setView(box).setPositiveButton("Включить", null).setNegativeButton("Отмена", null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (uid != profileUid || auth.currentUser?.isEmailVerified != true) { dialog.dismiss(); return@setOnClickListener }
            if (!store.syncAccess.enable(password.text.toString())) password.error =
                if (BuildConfig.SYNC_PASSWORD_SHA256.isBlank()) "В этой сборке не настроен первый доступ к синхронизации"
                else "Пароль доступа не подходит к этой сборке. Если вы уже синхронизировались, повторите проверку прежнего доступа."
            else { password.text?.clear(); dialog.dismiss(); connect(); render() }
        } }
        dialog.show()
    }

    private fun MainActivity.sendVerification() {
        val user = auth.currentUser ?: return
        if (verificationBusy) return
        if (lastVerificationSentAt != 0L && android.os.SystemClock.elapsedRealtime() - lastVerificationSentAt < 60_000) {
            toast("Повторная отправка доступна через минуту после предыдущей"); return
        }
        verificationBusy = true
        auth.setLanguageCode("ru")
        user.sendEmailVerification().addOnCompleteListener { sent ->
            verificationBusy = false
            if (isDestroyed || auth.currentUser?.uid != user.uid) return@addOnCompleteListener
            verificationMessage = if (sent.isSuccessful) "Письмо отправлено. Перейдите по ссылке и нажмите «Я подтвердил почту». Проверьте также папку «Спам»."
                else "Не удалось отправить письмо. ${authError(sent.exception)}"
            if (sent.isSuccessful) lastVerificationSentAt = android.os.SystemClock.elapsedRealtime()
            render()
        }
        render()
    }

    private fun MainActivity.refreshVerification(showResult: Boolean) {
        val user = auth.currentUser ?: return
        if (verificationBusy) return
        verificationBusy = true
        user.reload().continueWithTask { reloaded ->
            if (!reloaded.isSuccessful) throw reloaded.exception ?: IllegalStateException("Не удалось проверить почту")
            user.getIdToken(true)
        }.addOnCompleteListener { refreshed ->
            verificationBusy = false
            if (isDestroyed || auth.currentUser?.uid != user.uid) return@addOnCompleteListener
            if (refreshed.isSuccessful && user.isEmailVerified) {
                verificationMessage = "Почта подтверждена. Можно включить синхронизацию."
                if (cloud == null) connect()
            } else if (showResult) {
                verificationMessage = if (refreshed.isSuccessful) "Почта пока не подтверждена. Откройте ссылку из письма и повторите проверку."
                    else authError(refreshed.exception)
            }
            if (store.route == "settings") render()
        }
        if (showResult) render()
    }

    private fun authError(error: Exception?): String = when {
        error is FirebaseNetworkException -> "Нет соединения. Проверьте интернет и повторите попытку."
        else -> when ((error as? FirebaseAuthException)?.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Этот адрес уже зарегистрирован. Нажмите «Войти»."
            "ERROR_INVALID_EMAIL" -> "Проверьте адрес электронной почты."
            "ERROR_WEAK_PASSWORD" -> "Пароль не соответствует требованиям Firebase. Выберите более сложный пароль."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Включите Email/Password в Firebase Console → Authentication."
            "ERROR_TOO_MANY_REQUESTS" -> "Слишком много попыток. Попробуйте позже."
            "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_LOGIN_CREDENTIALS" -> "Проверьте почту и пароль или создайте аккаунт."
            else -> "Не удалось войти: ${error?.localizedMessage ?: "повторите попытку"}"
        }
    }
}
