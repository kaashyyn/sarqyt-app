package com.sarqyt.api

import kotlinx.serialization.Serializable

@Serializable enum class PushAudience { CUSTOMERS, PARTNERS, ALL }
@Serializable enum class PushCampaignStatus { DRAFT, QUEUED, RUNNING, COMPLETED, INTERRUPTED }
@Serializable data class PushCampaignRequest(val title: String, val body: String, val audience: PushAudience)
@Serializable data class PushCampaignDto(
    val id: String, val title: String, val body: String, val audience: PushAudience,
    val status: PushCampaignStatus, val createdAt: String,
    val devices: Int, val accepted: Int, val failed: Int, val skipped: Int,
)
@Serializable data class PushCampaignsResponse(val enabled: Boolean, val campaigns: List<PushCampaignDto>)
