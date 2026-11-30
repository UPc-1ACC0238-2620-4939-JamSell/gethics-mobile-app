package com.jamsell.gethics.livestock.domain.model

/** Granja: lo que la app necesita para mostrarla en la ficha del animal y para editarla. */
data class Farm(
    val id: String,
    val name: String,
    val location: String? = null,
    val ownerId: String = "",
    val sizeHectares: Double? = null
)
