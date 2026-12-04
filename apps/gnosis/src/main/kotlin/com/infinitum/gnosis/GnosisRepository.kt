package com.infinitum.gnosis

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Exposure findings source. The demo implementation keeps everything in memory on the device. */
interface GnosisRepository {
    val findings: StateFlow<List<Finding>>
    fun setStatus(id: String, status: FindingStatus)
}

/** Demo findings only. No scanner or breach index is connected in this build. */
class FakeGnosisRepository : GnosisRepository {

    private val store = MutableStateFlow(
        listOf(
            Finding(
                id = "f1",
                title = "Password reused on two accounts",
                area = Area.Accounts,
                severity = Severity.High,
                status = FindingStatus.Open,
                advice = "Change the password on each account and store them in a password manager.",
            ),
            Finding(
                id = "f2",
                title = "Two-step sign-in is off on email",
                area = Area.Accounts,
                severity = Severity.Critical,
                status = FindingStatus.Open,
                advice = "Turn on two-step sign-in for the mailbox that resets your other accounts.",
            ),
            Finding(
                id = "f3",
                title = "Screen lock is not set",
                area = Area.Devices,
                severity = Severity.High,
                status = FindingStatus.InProgress,
                advice = "Set a screen lock with at least six digits or a biometric plus a PIN.",
            ),
            Finding(
                id = "f4",
                title = "Old OS security patch",
                area = Area.Devices,
                severity = Severity.Medium,
                status = FindingStatus.Open,
                advice = "Install the latest system update when your device offers it.",
            ),
            Finding(
                id = "f5",
                title = "Location shared with a public link",
                area = Area.Sharing,
                severity = Severity.Medium,
                status = FindingStatus.Open,
                advice = "Revoke the public link on the shared folder and share with named people only.",
            ),
            Finding(
                id = "f6",
                title = "Address appears in an old breach",
                area = Area.Breaches,
                severity = Severity.Low,
                status = FindingStatus.Accepted,
                advice = "Watch for phishing that uses this address. Accepted until a new breach shows up.",
            ),
            Finding(
                id = "f7",
                title = "Recovery codes saved in a note",
                area = Area.Accounts,
                severity = Severity.Medium,
                status = FindingStatus.Resolved,
                advice = "Store recovery codes offline, not in a plain-text note.",
            ),
        ),
    )

    override val findings: StateFlow<List<Finding>> = store

    override fun setStatus(id: String, status: FindingStatus) {
        store.update { list -> list.map { if (it.id == id) it.copy(status = status) else it } }
    }
}
