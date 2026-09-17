package com.lifepro.smartvoice.apps

data class AppDefinition(
    val id: String,
    val displayName: String,
    val packageName: String,
    val supportsSearch: Boolean = false,
    val supportsNavigation: Boolean = false
)
