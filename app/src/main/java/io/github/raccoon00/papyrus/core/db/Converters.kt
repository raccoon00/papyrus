package io.github.raccoon00.papyrus.core.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json { ignoreUnknownKeys = true }
    private val stringList = ListSerializer(String.serializer())
    private val floatList = ListSerializer(Float.serializer())

    @TypeConverter
    fun fromStringList(value: List<String>?): String =
        json.encodeToString(stringList, value ?: emptyList())

    @TypeConverter
    fun toStringList(value: String?): List<String> =
        if (value.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString(stringList, value) }.getOrDefault(emptyList())

    @TypeConverter
    fun fromFloatList(value: List<Float>?): String =
        json.encodeToString(floatList, value ?: emptyList())

    @TypeConverter
    fun toFloatList(value: String?): List<Float> =
        if (value.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString(floatList, value) }.getOrDefault(emptyList())
}
