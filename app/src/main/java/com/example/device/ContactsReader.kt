package com.example.device

import android.content.Context
import android.provider.ContactsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DeviceContact(
    val id: String,
    val name: String,
    val phoneNumber: String
)

object ContactsReader {

    suspend fun loadContacts(context: Context): List<DeviceContact> = withContext(Dispatchers.IO) {
        val result = mutableListOf<DeviceContact>()
        val seenNumbers = HashSet<String>()

        try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )

            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) ?: "" else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "بدون نام" else "بدون نام"
                    val rawNumber = if (numIdx >= 0) cursor.getString(numIdx) ?: "" else ""
                    val clean = rawNumber.replace("\\s|-".toRegex(), "")
                    if (clean.isNotBlank() && seenNumbers.add(clean)) {
                        result.add(DeviceContact(id = id, name = name, phoneNumber = clean))
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w("ContactsReader", "READ_CONTACTS not granted: ${e.message}")
        } catch (e: Exception) {
            Log.e("ContactsReader", "Error reading contacts: ${e.message}")
        }

        result
    }
}
