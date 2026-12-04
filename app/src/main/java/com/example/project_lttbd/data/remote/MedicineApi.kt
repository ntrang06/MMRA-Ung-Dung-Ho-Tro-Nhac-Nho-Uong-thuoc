package com.example.project_lttbd.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

data class MedicineApiDto(
    @SerializedName("medicineId")
    val medicineId: String = "",

    @SerializedName("medicineName")
    val medicineName: String = "",

    @SerializedName("strength")
    val strength: String = "",

    @SerializedName("strengthUnit")
    val strengthUnit: String = "",

    @SerializedName("dosageForm")
    val dosageForm: String = "",

    @SerializedName("note")
    val note: String = "",

    @SerializedName("imageUrl")
    val imageUrl: String? = null,

    @SerializedName("version")
    val version: Int = 0,

    @SerializedName("createdAt")
    val createdAt: String? = null,

    @SerializedName("updatedAt")
    val updatedAt: String? = null,

    @SerializedName("catalogId")
    val catalogId: String? = null,

    @SerializedName("sourceSystem")
    val sourceSystem: String? = null,

    @SerializedName("sourceRecordId")
    val sourceRecordId: String? = null
)

data class MedicineRequestDto(
    val medicineName: String,
    val strength: String,
    val strengthUnit: String,
    val dosageForm: String,
    val note: String,
    val imageUrl: String?,
    val catalogId: String? = null,
    val sourceSystem: String? = null,
    val sourceRecordId: String? = null
)

data class MedicineUpdateRequestDto(
    val medicineName: String,
    val strength: String,
    val strengthUnit: String,
    val dosageForm: String,
    val note: String,
    val imageUrl: String?,
    val expectedVersion: Int,
    val catalogId: String? = null,
    val sourceSystem: String? = null,
    val sourceRecordId: String? = null
)

interface MedicineApi {

    @GET("api/v1/medicines")
    suspend fun getMedicines(
        @Header("Authorization")
        authorization: String
    ): List<MedicineApiDto>

    @GET("api/v1/medicines/{medicineId}")
    suspend fun getMedicine(
        @Header("Authorization")
        authorization: String,
        @Path("medicineId")
        medicineId: String
    ): MedicineApiDto

    @POST("api/v1/medicines")
    suspend fun addMedicine(
        @Header("Authorization")
        authorization: String,

        // B3.3: Bắt buộc gửi cùng khóa khi retry.
        @Header("Idempotency-Key")
        idempotencyKey: String,

        @Body
        medicine: MedicineRequestDto
    ): Response<MedicineApiDto>

    @PUT("api/v1/medicines/{medicineId}")
    suspend fun updateMedicine(
        @Header("Authorization")
        authorization: String,
        @Path("medicineId")
        medicineId: String,
        @Body
        medicine: MedicineUpdateRequestDto
    ): Response<MedicineApiDto>
}

object MedicineApiClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(
                ApiConfig.CONNECT_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .readTimeout(
                ApiConfig.READ_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .writeTimeout(
                ApiConfig.WRITE_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .callTimeout(
                ApiConfig.CALL_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .retryOnConnectionFailure(false)
            .build()
    }

    val api: MedicineApi by lazy {
        Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(httpClient)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
            .create(MedicineApi::class.java)
    }
}
