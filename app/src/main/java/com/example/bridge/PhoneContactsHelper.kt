package com.example.bridge

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PhoneContactsHelper {
  fun hasPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_CONTACTS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  suspend fun readSavedContacts(context: Context): List<Pair<String, String>> =
    withContext(Dispatchers.IO) {
      if (!hasPermission(context)) return@withContext emptyList()
      val results = LinkedHashMap<String, String>()
      val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
      )
      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        projection,
        null,
        null,
        "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
      )?.use { cursor ->
        val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
        val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
        while (cursor.moveToNext()) {
          val name = cursor.getString(nameIdx)?.trim().orEmpty()
          val rawNum = cursor.getString(numIdx)?.trim().orEmpty()
          val digits = rawNum.filter { it.isDigit() }
          if (name.isBlank() || digits.length < 7) continue
          val normalized = if (digits.startsWith("0")) "62${digits.drop(1)}" else digits
          results.putIfAbsent(normalized, name)
        }
      }
      results.entries.map { (phone, name) -> name to phone }
    }
}
