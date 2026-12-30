package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Allow long localized labels and larger accessibility fonts without competing for half a narrow row. */
@Composable
internal fun AdaptiveFormActions(
    secondary:@Composable (Modifier)->Unit,
    primary:@Composable (Modifier)->Unit
){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val stack=maxWidth < (360f * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
        if(stack){
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                secondary(Modifier.fillMaxWidth())
                primary(Modifier.fillMaxWidth())
            }
        }else{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                secondary(Modifier.weight(1f))
                primary(Modifier.weight(1f))
            }
        }
    }
}
