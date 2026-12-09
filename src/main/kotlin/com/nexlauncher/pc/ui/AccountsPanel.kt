package com.nexlauncher.pc.ui

import com.nexlauncher.pc.accounts.MicrosoftAccount
import javax.swing.JLabel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.DefaultListModel
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/** Microsoft sign-in through the device code flow, plus the stored account list. */
class AccountsPanel(app: LauncherState) : Screen(app) {

    private val accountModel = DefaultListModel<String>()
    private val accountList = themedList(accountModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val clientIdField = textField("Azure application (client) id")
    private val signInButton = NexButton("Sign in with Microsoft", primary = true) { signIn() }
    private val removeButton = NexButton("Remove", danger = true) { remove() }
    private val status = caption("")
    private val codeLabel = JLabel("—").apply {
        font = font(26, java.awt.Font.BOLD)
        foreground = Palette.accent
    }
    private val hint = caption("")
    private var accounts: List<MicrosoftAccount> = emptyList()

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = vertical(heading("Accounts"), caption("Sign in with a Microsoft account that owns Minecraft: Java Edition. Your password goes to Microsoft, never to this app."))

        val listCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(subheading("Signed in", 13))
            add(spacer(8))
            add(scroll(accountList, verticalAlways = true))
            add(spacer(8))
            add(horizontal(removeButton))
        }

        clientIdField.maximumSize = Dimension(320, 32)
        clientIdField.alignmentX = LEFT_ALIGNMENT

        val signInCard = Card(16, Palette.surfaceHigh, Palette.border, 20).apply {
            add(subheading("Add an account", 14))
            add(spacer(6))
            add(caption("An Azure client id is needed for sign-in.").apply {
                toolTipText = "An application id belongs to whoever registers the app, so the launcher cannot ship one."
            })
            add(spacer(10))
            add(clientIdField)
            add(spacer(10))
            add(signInButton)
            add(spacer(14))
            add(caption("YOUR CODE"))
            codeLabel.alignmentX = LEFT_ALIGNMENT
            add(codeLabel)
            hint.alignmentX = LEFT_ALIGNMENT
            add(hint)
            add(spacer(10))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
        }

        val body = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            add(listCard)
            add(signInCard)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        app.onChange { refresh() }
    }

    override fun refresh() {
        accounts = runCatching { app.accounts.list() }.getOrElse { emptyList() }
        val labels = accounts.map { "${it.name}  ·  ${it.uuid.take(8)}…" + if (it.expired) "  ·  expired" else "" }
        val current = (0 until accountModel.size()).map { accountModel.get(it) }
        if (current != labels) {
            accountModel.clear()
            labels.forEach { accountModel.addElement(it) }
        }
        if (accounts.isEmpty()) {
            hint.text = "No account yet. Offline mode still starts single player."
        }
        removeButton.isEnabled = accounts.isNotEmpty()
    }

    private fun signIn() {
        val clientId = clientIdField.text.trim()
        if (clientId.isBlank()) {
            status.foreground = Palette.danger
            status.text = "Paste your Azure application (client) id first."
            return
        }
        signInButton.isEnabled = false
        status.foreground = Palette.muted
        status.text = "Requesting a device code from Microsoft…"
        background(
            work = {
                app.signIn(clientId) { code ->
                    SwingUtilities.invokeLater {
                        codeLabel.text = code.userCode
                        status.text = "Waiting for you to finish sign-in in the browser…"
                        hint.text = "If the browser does not open, go to ${code.verificationUri} and enter the code."
                        app.openUrl(code.verificationUri)
                    }
                }
            },
            done = { result ->
                signInButton.isEnabled = true
                result.onSuccess { account ->
                    codeLabel.text = "—"
                    hint.text = ""
                    status.foreground = Palette.accent
                    status.text = "Signed in as ${account.name}."
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Sign-in failed: ${error.message}"
                }
            }
        )
    }

    private fun remove() {
        val index = accountList.selectedIndex
        val account = accounts.getOrNull(index) ?: run {
            status.text = "Select an account first."
            return
        }
        app.signOut(account.uuid)
        status.foreground = Palette.muted
        status.text = "Removed ${account.name}."
    }
}
