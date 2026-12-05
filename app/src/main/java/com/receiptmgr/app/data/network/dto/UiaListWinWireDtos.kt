package com.receiptmgr.app.data.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * UIA POST /mid/v1/listwin 請求 DTO (明文 JSON)
 */
@Serializable
data class UiaListWinRequestDto(
    @SerialName("data")
    val data: UiaListWinRequestDataDto,
    @SerialName("access_token")
    val accessToken: String
)

@Serializable
data class UiaListWinRequestDataDto(
    @SerialName("periods")
    val periods: List<String>
)

/**
 * UIA POST /mid/v1/listwin 回應外殼 DTO
 */
@Serializable
data class UiaListWinResponseDto(
    @SerialName("result")
    val result: Int = -999,
    @SerialName("id")
    val id: String? = null,
    @SerialName("message")
    val message: String? = null,
    @SerialName("payload")
    val payload: UiaListWinPayloadDto? = null
)

@Serializable
data class UiaListWinPayloadDto(
    @SerialName("list")
    val list: List<UiaWinPeriodItemDto> = emptyList(),
    @SerialName("token")
    val token: String? = null
)

@Serializable
data class UiaWinPeriodItemDto(
    @SerialName("period")
    val period: String = "",
    @SerialName("start_ts")
    val startTs: Long = 0L,
    @SerialName("end_ts")
    val endTs: Long = 0L,
    @SerialName("win_data")
    val winData: List<UiaWinGroupDto> = emptyList(),
    @SerialName("rmts")
    val rmts: List<UiaRemitScheduleDto> = emptyList()
)

@Serializable
data class UiaWinGroupDto(
    @SerialName("nums")
    val nums: List<String> = emptyList(),
    @SerialName("wins")
    val wins: List<UiaWinPrizeRuleDto> = emptyList(),
    @SerialName("type")
    val type: String = "",
    @SerialName("desc")
    val desc: String = ""
)

@Serializable
data class UiaWinPrizeRuleDto(
    @SerialName("code")
    val code: String = "",
    @SerialName("bonus")
    val bonus: Int = 0
)

@Serializable
data class UiaRemitScheduleDto(
    @SerialName("type")
    val type: Int = 0,
    @SerialName("modify_at")
    val modifyAt: Long = 0L,
    @SerialName("transfer_at")
    val transferAt: Long = 0L
)
