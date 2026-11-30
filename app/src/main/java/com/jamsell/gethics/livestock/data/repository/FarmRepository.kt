package com.jamsell.gethics.livestock.data.repository

import com.jamsell.gethics.livestock.data.FarmService
import com.jamsell.gethics.livestock.data.UpdateFarmRequest
import com.jamsell.gethics.livestock.data.toFarm
import com.jamsell.gethics.livestock.domain.model.Farm
import com.jamsell.gethics.shared.common.Resource
import com.jamsell.gethics.shared.data.remote.errorMessage
import java.io.IOException

/** Granjas. Sin cache: si no hay conexion el llamador decide que mostrar en su lugar. Ver y editar una granja necesita al backend. */
class FarmRepository(private val service: FarmService) {

    suspend fun getFarm(id: String): Resource<Farm> =
        try {
            val response = service.getFarm(id)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                Resource.Success(body.toFarm())
            } else {
                Resource.Error(response.errorMessage())
            }
        } catch (e: IOException) {
            Resource.Error(CONNECTION_ERROR)
        }

    /** US-32. Escenario 1: guarda nombre, ubicacion y tamano. 409: el nombre ya lo usa otra granja del dueno. */
    suspend fun updateFarm(id: String, name: String, location: String, sizeHectares: Double?): Resource<Farm> =
        try {
            val response = service.updateFarm(id, UpdateFarmRequest(name, location, sizeHectares))
            val body = response.body()
            if (response.isSuccessful && body != null) Resource.Success(body.toFarm()) else Resource.Error(response.errorMessage())
        } catch (e: IOException) {
            Resource.Error(CONNECTION_ERROR)
        }
}

const val FARM_NOT_FOUND = "No se encontró la granja"
