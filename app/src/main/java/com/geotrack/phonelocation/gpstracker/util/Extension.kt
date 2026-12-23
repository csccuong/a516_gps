package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import android.graphics.drawable.Drawable

fun Context.getAvatarDrawable(name: String, displayName: String = ""): Drawable {
    return AvatarUtils.createAvatarDrawable(this, name, displayName)
}
