
package com.example.project_lttbd.data.remote

import android.util.Log
import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.remote.dto.ScheduleInputDto
import com.example.project_lttbd.data.remote.dto.ScheduleResponseDto
import com.example.project_lttbd.data.remote.dto.ScheduleUpdateDto
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import retrofit2.Response
import java.io.IOException

private const val SCHEDULE_REPOSITORY_LOG_TAG = "MMRA_API_ERROR"

class ScheduleException(
    message: String,
    val errorCode: String? = null,
    val httpCode: Int? = null
) : Exception(message)

class ScheduleRepository(
    private val api: ScheduleApi = ScheduleApiClient.api
) {

    suspend fun listSchedules(
        session: AccountSession = AccountSessionManager.getActiveSession()
    ): List<ScheduleResponseDto> {
        return requireBody(
            execute(
                operation = "GET /api/v1/schedules",
                session = session
            ) { authorization ->
                api.listSchedules(authorization)
            }
        )
    }

    suspend fun getSchedule(
        scheduleId: String,
        session: AccountSession = AccountSessionManager.getActiveSession()
    ): ScheduleResponseDto {
        return requireBody(
            execute(
                operation = "GET /api/v1/schedules/{scheduleId}",
                session = session
            ) { authorization ->
                api.getSchedule(
                    authorization,
                    scheduleId
                )
            }
        )
    }

    suspend fun createSchedule(
        body: ScheduleInputDto,
        session: AccountSession = AccountSessionManager.getActiveSession()
    ): ScheduleResponseDto {
        return requireBody(
            execute(
                operation = "POST /api/v1/schedules",
                isWrite = true,
                session = session
            ) { authorization ->
                api.createSchedule(
                    authorization,
                    body
                )
            }
        )
    }

    suspend fun updateSchedule(
        scheduleId: String,
        body: ScheduleUpdateDto,
        session: AccountSession = AccountSessionManager.getActiveSession()
    ): ScheduleResponseDto {
        return requireBody(
            execute(
                operation = "PUT /api/v1/schedules/{scheduleId}",
                isWrite = true,
                session = session
            ) { authorization ->
                api.updateSchedule(
                    authorization,
                    scheduleId,
                    body
                )
            }
        )
    }

    suspend fun deleteSchedule(
        scheduleId: String,
        expectedVersion: Int,
        session: AccountSession = AccountSessionManager.getActiveSession()
    ) {
        execute(
            operation = "DELETE /api/v1/schedules/{scheduleId}",
            isWrite = true,
            session = session
        ) { authorization ->
            api.deleteSchedule(
                authorization,
                scheduleId,
                expectedVersion
            )
        }
    }

    private suspend fun <T> execute(
        operation: String,
        isWrite: Boolean = false,
        session: AccountSession,
        call: suspend (String) -> Response<T>
    ): Response<T> {
        val uid = session.uid

        if (
            uid.isBlank() ||
            session.auth.currentUser?.uid != uid
        ) {
            throw ScheduleException(
                "Vui lòng đăng nhập lại.",
                "unauthenticated"
            )
        }

        Log.i(
            SCHEDULE_REPOSITORY_LOG_TAG,
            "BEGIN $operation | uid=$uid"
        )

        val authorization = try {
            BackendSession.authorizationHeader(session)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ensureSameUser(session)

            Log.e(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "$operation: lỗi lấy phiên xác thực",
                error
            )

            throw ScheduleException(
                "Chưa xác thực được phiên đăng nhập. " +
                        "Vui lòng kiểm tra kết nối và thử lại.",
                "auth_unavailable"
            )
        }

        ensureSameUser(session)

        try {
            val response = call(authorization)

            ensureSameUser(session, response)

            if (!response.isSuccessful) {
                Log.e(
                    SCHEDULE_REPOSITORY_LOG_TAG,
                    "$operation: HTTP ${response.code()}"
                )

                throw apiError(
                    response = response,
                    isWrite = isWrite
                )
            }

            Log.i(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "DONE $operation: HTTP ${response.code()} | uid=$uid"
            )

            return response
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ScheduleException) {
            throw error
        } catch (error: IOException) {
            ensureSameUser(session)

            Log.e(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "$operation: ${error.javaClass.simpleName}: ${error.message}",
                error
            )

            throw ScheduleException(
                message = if (isWrite) {
                    uncertainWriteMessage()
                } else {
                    "Không kết nối được máy chủ. " +
                            "Vui lòng kiểm tra kết nối và thử lại."
                },
                errorCode = "network_error"
            )
        } catch (error: JsonParseException) {
            ensureSameUser(session)

            Log.e(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "$operation: lỗi đọc dữ liệu JSON",
                error
            )

            throw ScheduleException(
                "Máy chủ trả về dữ liệu chưa hợp lệ. " +
                        "Vui lòng tải lại danh sách trước khi thử lại.",
                "invalid_response"
            )
        } catch (error: Exception) {
            ensureSameUser(session)

            Log.e(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "$operation: lỗi chưa được phân loại",
                error
            )

            throw error
        } finally {
            if (isWrite) {
                SessionDataCache.invalidateMedicationData(
                    ownerUid = uid
                )
            }
        }
    }

    private fun ensureSameUser(
        session: AccountSession,
        response: Response<*>? = null
    ) {
        if (session.auth.currentUser?.uid != session.uid) {
            response?.errorBody()?.close()

            throw CancellationException(
                "Phiên tài khoản đã thay đổi hoặc không còn hợp lệ."
            )
        }
    }

    private fun <T> requireBody(
        response: Response<T>
    ): T {
        val body = response.body()

        if (body == null) {
            Log.e(
                SCHEDULE_REPOSITORY_LOG_TAG,
                "HTTP ${response.code()}: không có dữ liệu phản hồi"
            )

            throw ScheduleException(
                "Chưa nhận được dữ liệu hợp lệ. " +
                        "Vui lòng tải lại danh sách trước khi thử lại.",
                "invalid_response"
            )
        }

        return body
    }

    private fun apiError(
        response: Response<*>,
        isWrite: Boolean
    ): ScheduleException {
        val code = runCatching {
            val text = response.errorBody()?.use {
                it.string()
            } ?: return@runCatching null

            val detail = JsonParser.parseString(text)
                .asJsonObject
                .get("detail")

            if (detail?.isJsonObject == true) {
                detail.asJsonObject
                    .get("code")
                    ?.asString
            } else {
                null
            }
        }.getOrNull()

        Log.e(
            SCHEDULE_REPOSITORY_LOG_TAG,
            "API_ERROR HTTP ${response.code()}, code=${code?.take(80)}"
        )

        val message = when (response.code()) {
            401 ->
                "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."

            403 ->
                "Bạn không có quyền thực hiện thao tác này."

            404 -> {
                if (code == "medicine_not_found") {
                    "Thuốc không còn tồn tại. Vui lòng chọn lại thuốc."
                } else {
                    "Lịch uống không còn tồn tại. " +
                            "Vui lòng tải lại danh sách."
                }
            }

            409 ->
                "Lịch đã thay đổi. " +
                        "Vui lòng tải lại trước khi thao tác tiếp."

            422 ->
                "Thông tin lịch uống chưa hợp lệ. " +
                        "Vui lòng kiểm tra lại."

            429 ->
                "Bạn thao tác quá nhanh. " +
                        "Vui lòng đợi một lúc rồi thử lại."

            in 500..599 -> {
                if (isWrite) {
                    uncertainWriteMessage()
                } else {
                    "Máy chủ đang gặp sự cố. Vui lòng thử lại sau."
                }
            }

            else -> {
                if (isWrite) {
                    uncertainWriteMessage()
                } else {
                    "Chưa tải được lịch uống. Vui lòng thử lại."
                }
            }
        }

        return ScheduleException(
            message = message,
            errorCode = code,
            httpCode = response.code()
        )
    }

    private fun uncertainWriteMessage(): String {
        return "Chưa xác nhận được kết quả lưu hoặc xóa. " +
                "Vui lòng tải lại danh sách trước khi thử lại."
    }
}
