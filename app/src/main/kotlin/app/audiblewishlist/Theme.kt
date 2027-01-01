package app.audiblewishlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The colors and text styles of DESIGN.md. */
object Look {
    val background = Color(0xFF101114)
    val surface = Color(0xFF191B1F)
    val raised = Color(0xFF23262B)
    val line = Color(0xFF2C2F35)
    val outline = Color(0xFF4A4E57)
    val text = Color(0xFFECEEF0)
    val muted = Color(0xFFA0A4AD)
    val good = Color(0xFF8FD6B0)
    val soon = Color(0xFFF0B36A)
    val audible = Color(0xFFF7941D)
    val goodreads = Color(0xFF55B867)
    val warning = Color(0xFF2B1D1B)

    val big = TextStyle(fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold)
    val title = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val tiny = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
    val stars = TextStyle(fontSize = 14.sp, lineHeight = 16.sp)
}

private val colors = darkColorScheme(
    primary = Look.text, onPrimary = Look.background, background = Look.background, onBackground = Look.text,
    surface = Look.background, onSurface = Look.text, onSurfaceVariant = Look.muted, outline = Look.outline,
    outlineVariant = Look.line, surfaceContainerLow = Look.surface, surfaceContainerHighest = Look.raised,
)

@Composable
fun Theme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 52.dp), enabled, RoundedCornerShape(8.dp),
    ButtonDefaults.buttonColors(containerColor = Look.text, contentColor = Look.background),
) { Text(text, style = Look.body, fontWeight = FontWeight.Medium) }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = OutlinedButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(8.dp),
    ButtonDefaults.outlinedButtonColors(contentColor = Look.text), border = BorderStroke(1.dp, Look.outline),
) { Text(text, style = Look.body, fontWeight = FontWeight.Medium) }

/** A button small enough to sit beside another one in a list row. Solid for the main action. */
@Composable
fun SmallButton(text: String, solid: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, Modifier.heightIn(min = 40.dp), enabled, RoundedCornerShape(8.dp),
    ButtonDefaults.buttonColors(
        containerColor = if (solid) Look.text else Look.raised, contentColor = if (solid) Look.background else Look.text,
        disabledContainerColor = Look.raised, disabledContentColor = Look.muted,
    ),
    border = if (solid) null else BorderStroke(1.dp, Look.outline), contentPadding = PaddingValues(horizontal = 12.dp),
) { Text(text, style = Look.small, fontWeight = FontWeight.Medium, maxLines = 1) }

@Composable
fun LinkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = TextButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = PaddingValues(0.dp),
    colors = ButtonDefaults.textButtonColors(contentColor = Look.text),
) { Text(text, style = Look.small, textDecoration = TextDecoration.Underline) }
