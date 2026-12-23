package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import android.content.SharedPreferences

object UserUidUtils {
    private var sharePref: SharedPreferences? = null

    @JvmStatic
    fun init(context: Context) {
        if (sharePref == null) {
            sharePref = context.getSharedPreferences("data", Context.MODE_PRIVATE)
        }
    }

    fun getUserUuid(): String {
        return sharePref?.getString("user_uuid", "") ?: ""
    }

    fun getUserUuid(context: Context): String {
        val pre = context.getSharedPreferences("data", Context.MODE_PRIVATE)
        return pre.getString("user_uuid", "") ?: ""
    }


    private fun Int.getRandomString(): String {
        val allowedChars = ('A'..'Z') + ('0'..'9')
        return (1..this)
            .map { allowedChars.random() }
            .joinToString("")
    }
    fun generateUserUuid(context: Context): String {
        val randomUuid = 6.getRandomString()
        val pre = context.getSharedPreferences("data", Context.MODE_PRIVATE)
        val editor = pre.edit()
        editor.putString("user_uuid", randomUuid)
        editor.apply()
        return randomUuid
    }

    fun updateUserUuid(context: Context, firebaseAuthId: String?) {
        val pre = context.getSharedPreferences("data", Context.MODE_PRIVATE)
        val editor = pre.edit()
        editor.putString("user_uuid", firebaseAuthId)
        editor.apply()
    }
}