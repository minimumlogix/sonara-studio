package com.example.data

import com.example.R
import com.example.model.BundledAsset

object AssetMapper {
    fun drawableResFor(assetId: String): Int = when (assetId) {
        BundledAsset.OBSIDIAN_AURORA.id -> R.drawable.img_wall_obsidian_aurora
        BundledAsset.SYNTH_HORIZON.id -> R.drawable.img_wall_synth_horizon
        BundledAsset.LOFI_VINYL.id -> R.drawable.img_cover_lofi_vinyl
        BundledAsset.MIDNIGHT_RAIN.id -> R.drawable.img_wall_midnight_rain
        else -> 0
    }
}
