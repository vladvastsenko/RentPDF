package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import fi.vladi.rentpdf.R
import fi.vladi.rentpdf.billing.*
import fi.vladi.rentpdf.data.Plan
import fi.vladi.rentpdf.BuildConfig

@Composable
fun PlansScreen(l: Labels, state: PremiumUiState, restore: () -> Unit, buy: (String) -> Unit, manage: () -> Unit) {
    val entitlement = state.entitlement
    var pendingQaOffer by remember { mutableStateOf<String?>(null) }
    if(BuildConfig.BILLING_QA)pendingQaOffer?.let{id->
        AlertDialog(onDismissRequest={pendingQaOffer=null},title={Text("RentPDF Billing QA")},
            text={Text(l.s(R.string.billing_test_mode))},
            confirmButton={TextButton(enabled=state.canBuy&&state.offers.any{it.id==id},onClick={pendingQaOffer=null;buy(id)}){Text(l.s(R.string.confirm))}},
            dismissButton={TextButton(onClick={pendingQaOffer=null}){Text(l.s(R.string.cancel))}})
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp).testTag("plans-screen"),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(BuildConfig.BILLING_QA)Text(l.s(R.string.billing_test_mode),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.error)
        Text(l.s(R.string.plan_sign_free),style=MaterialTheme.typography.bodyMedium)
        PlanCard(l,l.s(R.string.plan_free),entitlement.plan==Plan.FREE,
            listOf(R.string.plan_one_property,R.string.plan_core,R.string.plan_basic_reports,R.string.plan_offline,R.string.plan_no_ads))
        PlanCard(l,l.s(R.string.premium),entitlement.premium,
            listOf(R.string.plan_unlimited_properties,R.string.plan_core,R.string.plan_advanced_reports,
                R.string.plan_no_ads,R.string.templates_title,R.string.backup_create,R.string.lease_agreement)) {
            if (BuildConfig.DEVELOPER_PREMIUM) Text(l.s(R.string.dev_mode),style=MaterialTheme.typography.bodySmall)
            if (state.enabled) {
                Text(l.s(R.string.billing_offline_limit,PremiumPolicy.OFFLINE_DAYS),style=MaterialTheme.typography.bodySmall)
                if (state.refreshing || state.purchasing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.purchaseError) Text(l.s(R.string.failed),color=MaterialTheme.colorScheme.error)
                when(state.status) {
                    PremiumStatus.PENDING -> Text(l.s(R.string.billing_pending))
                    PremiumStatus.OFFLINE -> Text(l.s(R.string.billing_offline))
                    PremiumStatus.UNAVAILABLE -> Text(l.s(R.string.billing_unavailable))
                    else -> Unit
                }
                if (!entitlement.premium) {
                    state.offers.forEach { option ->
                        val price=option.price+" / "+l.s(if(option.period==PremiumPeriod.MONTH)R.string.plan_month else R.string.plan_year)
                        if (option.trialDays>0) Text(l.s(R.string.plan_trial,option.trialDays),style=MaterialTheme.typography.labelLarge)
                        Button(enabled=state.canBuy,onClick={if(BuildConfig.BILLING_QA)pendingQaOffer=option.id else buy(option.id)},modifier=Modifier.fillMaxWidth().testTag("premium-"+option.id)){
                            Text(l.s(R.string.billing_subscribe)+" · "+price)
                        }
                    }
                    if(state.offers.isNotEmpty())Text(l.s(R.string.billing_renewal),style=MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(enabled=!state.refreshing&&!state.purchasing,onClick=restore,modifier=Modifier.fillMaxWidth().testTag("premium-restore")){
                    Text(l.s(R.string.billing_restore))
                }
                TextButton(onClick=manage,modifier=Modifier.fillMaxWidth().testTag("premium-manage")){Text(l.s(R.string.billing_manage))}
            } else if (!BuildConfig.DEVELOPER_PREMIUM) {
                Text(l.s(R.string.plan_payments_disabled),style=MaterialTheme.typography.bodySmall)
            }
        }
        PlanCard(l,l.s(R.string.plan_personal),entitlement.plan==Plan.PERSONAL,
            listOf(R.string.plan_one_property,R.string.plan_advanced_reports)) {
            Text(l.s(R.string.billing_personal_planned),style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PlanCard(l:Labels,title:String,current:Boolean,features:List<Int>,content:@Composable ColumnScope.()->Unit={}){
    OutlinedCard(Modifier.fillMaxWidth(),colors=CardDefaults.outlinedCardColors(containerColor=MaterialTheme.colorScheme.surface)){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                if(current)Text(l.s(R.string.plan_current),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelLarge)
            }
            features.forEach{f->Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Default.Check,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
                Text(l.s(f),style=MaterialTheme.typography.bodyMedium,modifier=Modifier.weight(1f))
            }}
            content()
        }
    }
}
