package com.francisco.nexoappslabs

data class ExpandableCategoryItem(
    val category: AppCategory,
    var isExpanded: Boolean = false
)