package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONObject

enum class OperationType { CREATE, UPDATE, DELETE, LIST, GET, WRITE }

object FirestoreErrorHandler {
    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String?
    ): Nothing {
        val currentUser = Firebase.auth.currentUser
        val errJson = JSONObject().apply {
            put("error", error.message ?: "Unknown Firestore error")
            put("operationType", operationType.name.lowercase())
            put("path", path ?: JSONObject.NULL)
            put("authInfo", JSONObject().apply {
                put("userId", currentUser?.uid ?: JSONObject.NULL)
                put("email", currentUser?.email ?: JSONObject.NULL)
                put("emailVerified", currentUser?.isEmailVerified ?: false)
                put("isAnonymous", currentUser?.isAnonymous ?: false)
            })
        }.toString()

        Log.e("FirestoreError", errJson, error)
        throw IllegalStateException("Firestore error: $errJson", error)
    }

    fun logFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String?
    ) {
        val currentUser = Firebase.auth.currentUser
        val errJson = JSONObject().apply {
            put("error", error.message ?: "Unknown Firestore error")
            put("operationType", operationType.name.lowercase())
            put("path", path ?: JSONObject.NULL)
            put("authInfo", JSONObject().apply {
                put("userId", currentUser?.uid ?: JSONObject.NULL)
                put("email", currentUser?.email ?: JSONObject.NULL)
                put("emailVerified", currentUser?.isEmailVerified ?: false)
                put("isAnonymous", currentUser?.isAnonymous ?: false)
            })
        }.toString()
        Log.e("FirestoreError", errJson, error)
    }
}
