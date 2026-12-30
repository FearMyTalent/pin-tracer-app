package nl.golfgps.phone

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nl.golfgps.core.Gender
import nl.golfgps.core.Player
import nl.golfgps.core.Tee
import nl.golfgps.core.advisedTee

/** Invulvak zonder rand, donkergroen op crème. */
@Composable
fun Field(
    text: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "–",
    keyboard: KeyboardType = KeyboardType.Text, align: TextAlign = TextAlign.Start,
) {
    val focus = LocalFocusManager.current
    BasicTextField(
        text, onChange, modifier, textStyle = Type.title3.copy(color = Forest, textAlign = align), singleLine = true, cursorBrush = SolidColor(Pine),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, keyboardType = keyboard, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions { focus.clearFocus() },
    ) { field ->
        Box(contentAlignment = if (align == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart) {
            if (text.isEmpty()) Text(hint, color = Caption.copy(alpha = 0.55f), style = Type.title3)
            field()
        }
    }
}

/** Handicap en tabel, voor jezelf of een medespeler. Een keer invullen: de app rekent er per baan en tee de baanhandicap mee uit. */
@Composable
fun HandicapFields(player: Player, title: String, tees: List<Tee> = Tee.entries, onChange: (Player) -> Unit) {
    var text by remember { mutableStateOf(player.handicap?.let(::handicapText).orEmpty()) }
    SectionTitle(title)
    Block {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Handicap", Modifier.weight(1f), style = Type.title3)
            // Bij elke toets bewaren, zodat er niets kwijtraakt als je het scherm sluit.
            Field(text, {
                text = it
                onChange(player.copy(handicap = readHandicap(it)))
            }, Modifier.width(120.dp).padding(vertical = 12.dp).semantics { contentDescription = "Handicap" }, keyboard = KeyboardType.Decimal, align = TextAlign.End)
        }
        if (text.isNotEmpty() && readHandicap(text) == null) {
            Text("Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4.", Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), Color(0.75f, 0.1f, 0.1f))
        }
    }
    player.advisedTee(tees)?.let { SmallPrint("Advies: speel van tee ${it.label.lowercase()}") }
    SectionTitle("Handicaptabel")
    Block {
        for (gender in Gender.entries) {
            if (gender != Gender.MEN) Line()
            val isChosen = player.gender == gender
            Row(
                Modifier.fillMaxWidth().selectable(isChosen, role = Role.RadioButton) { onChange(player.copy(gender = gender)) }
                    .heightIn(min = 52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (gender == Gender.MEN) "Heren" else "Dames", Modifier.weight(1f))
                if (isChosen) Icon(Icons.Check, null, Modifier.size(24.dp), Pine)
            }
        }
    }
    SmallPrint(
        "De app rekent hiermee je baanhandicap uit met de tabel van de club, en verdeelt je extra slagen over de holes. Je vult alleen je slagen in; de Stablefordpunten staan op de scorekaart.\n\n" +
            "De punten tellen met je volle baanhandicap. Bij een wedstrijd kan de club een percentage gebruiken. Een plushandicap (beter dan 0) kan niet.",
    )
}
