package com.example.money_time.presentation.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector

fun categoryIconFor(iconName: String): ImageVector = when (iconName) {
    "ShoppingCart" -> Icons.Filled.ShoppingCart
    "DirectionsCar" -> Icons.Filled.DirectionsCar
    "Restaurant" -> Icons.Filled.Restaurant
    "Movie" -> Icons.Filled.Movie
    "LocalHospital" -> Icons.Filled.LocalHospital
    "Home" -> Icons.Filled.Home
    "Checkroom" -> Icons.Filled.Checkroom
    "AttachMoney" -> Icons.Filled.AttachMoney
    "Work" -> Icons.Filled.Work
    else -> Icons.Filled.MoreHoriz
}
