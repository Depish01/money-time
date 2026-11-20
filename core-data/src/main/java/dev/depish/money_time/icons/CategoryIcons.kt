package dev.depish.money_time.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Lives next to [dev.depish.money_time.data.DefaultCategories], which produces the icon names: the
 * watch and the phone must resolve the same name to the same icon, so there is one mapping only.
 *
 * Names are what is stored and synced, so an entry may be added but never renamed. A watch on an
 * older build that does not know a newer name falls back to [Icons.Filled.MoreHoriz].
 */
private val iconsByName: Map<String, ImageVector> = linkedMapOf(
    "ShoppingCart" to Icons.Filled.ShoppingCart,
    "Restaurant" to Icons.Filled.Restaurant,
    "LocalCafe" to Icons.Filled.LocalCafe,
    "Fastfood" to Icons.Filled.Fastfood,
    "DirectionsCar" to Icons.Filled.DirectionsCar,
    "LocalGasStation" to Icons.Filled.LocalGasStation,
    "DirectionsBus" to Icons.Filled.DirectionsBus,
    "LocalTaxi" to Icons.Filled.LocalTaxi,
    "Flight" to Icons.Filled.Flight,
    "Home" to Icons.Filled.Home,
    "Bolt" to Icons.Filled.Bolt,
    "Wifi" to Icons.Filled.Wifi,
    "PhoneAndroid" to Icons.Filled.PhoneAndroid,
    "Subscriptions" to Icons.Filled.Subscriptions,
    "LocalHospital" to Icons.Filled.LocalHospital,
    "LocalPharmacy" to Icons.Filled.LocalPharmacy,
    "FitnessCenter" to Icons.Filled.FitnessCenter,
    "Spa" to Icons.Filled.Spa,
    "ContentCut" to Icons.Filled.ContentCut,
    "Checkroom" to Icons.Filled.Checkroom,
    "ShoppingBag" to Icons.Filled.ShoppingBag,
    "Movie" to Icons.Filled.Movie,
    "SportsEsports" to Icons.Filled.SportsEsports,
    "School" to Icons.Filled.School,
    "ChildCare" to Icons.Filled.ChildCare,
    "Pets" to Icons.Filled.Pets,
    "CardGiftcard" to Icons.Filled.CardGiftcard,
    "AttachMoney" to Icons.Filled.AttachMoney,
    "Work" to Icons.Filled.Work,
    "Savings" to Icons.Filled.Savings,
    "MoreHoriz" to Icons.Filled.MoreHoriz,
    // Accounts. In the same map so that one lookup resolves any stored icon name.
    "AccountBalanceWallet" to Icons.Filled.AccountBalanceWallet,
    "CreditCard" to Icons.Filled.CreditCard,
    "Payments" to Icons.Filled.Payments,
    "AccountBalance" to Icons.Filled.AccountBalance,
)

/** Account icons first: what a card, cash or a bank looks like. */
val accountIconNames: List<String> =
    listOf("AccountBalanceWallet", "CreditCard", "Payments", "AccountBalance", "Savings", "PhoneAndroid", "Work")

// Declared before categoryIconNames on purpose: top-level properties initialise in file order.
private val accountOnlyIcons = setOf("AccountBalanceWallet", "CreditCard", "Payments", "AccountBalance")

/** Every icon a category can be given, in the order the picker shows them. */
val categoryIconNames: List<String> = iconsByName.keys.filterNot { it in accountOnlyIcons }

fun categoryIconFor(iconName: String): ImageVector = iconsByName[iconName] ?: Icons.Filled.MoreHoriz
