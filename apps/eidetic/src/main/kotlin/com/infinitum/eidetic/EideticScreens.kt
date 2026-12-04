package com.infinitum.eidetic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.infinitum.core.designsystem.InfinitumColors
import com.infinitum.core.designsystem.InfinitumDivider
import com.infinitum.core.designsystem.InfinitumPrimaryButton
import com.infinitum.core.designsystem.InfinitumTopBar
import com.infinitum.core.designsystem.VerticalGap

/** First-run consent. Every scope starts OFF; nothing personal is read until a scope is saved as "on". */
@Composable
fun ConsentScreen(controller: ConsentController) {
    val draft = remember { mutableStateMapOf<ConsentScope, Boolean>().apply {
        ConsentScope.entries.forEach { put(it, false) }
    } }

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Your consent")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "Eidetic only touches personal data you allow here. Every switch starts off. You can change them later in Settings.",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
            }
            items(ConsentScope.entries) { scope ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(text = scope.label, color = InfinitumColors.Ink)
                        Text(text = scope.explanation, color = InfinitumColors.Slate)
                    }
                    Switch(
                        checked = draft[scope] == true,
                        onCheckedChange = { draft[scope] = it },
                    )
                }
                InfinitumDivider()
            }
            item {
                VerticalGap(16)
                InfinitumPrimaryButton(
                    text = "Save choices",
                    onClick = { controller.saveAll(draft.toMap()) },
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalGap(16)
            }
        }
    }
}

/** Identity facts, always masked. Reads only the demo repository and the stored consent state. */
@Composable
fun IdentityScreen(repository: EideticRepository, controller: ConsentController) {
    val facts by repository.facts.collectAsState()
    val answers by controller.answers.collectAsState()
    val allowed = EideticRules.allowedScopes(answers)

    Column(modifier = Modifier.fillMaxSize()) {
        InfinitumTopBar(title = "Identity")
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(
                    text = "Shared with tools: ${if (allowed.isEmpty()) "nothing" else allowed.joinToString { it.label }}",
                    color = InfinitumColors.Slate,
                )
                VerticalGap(8)
            }
            items(facts, key = { it.id }) { fact ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(text = fact.label, color = InfinitumColors.Ink)
                    Text(
                        text = "${maskedValue(fact)}  ·  ${if (fact.verified) "verified" else "not verified"}",
                        color = InfinitumColors.Slate,
                    )
                }
                InfinitumDivider()
            }
        }
    }
}

/** Values are shown masked on screen: emails keep the domain, other values keep the last four characters. */
private fun maskedValue(fact: IdentityFact): String =
    if (fact.value.contains('@')) EideticRules.maskEmail(fact.value) else EideticRules.maskTail(fact.value)
