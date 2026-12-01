package com.pearparinya.automovie

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Personal BYOK: key is entered on-device, encrypted by Android Keystore, excluded from backups. */
internal class GeminiSettings(context: Context,private val provider: StoryProvider=StoryProvider.GEMINI, private val slot: Int=0) {
    init { require(slot in 0..4 && (provider==StoryProvider.GEMINI || slot==0)) { "ช่องคีย์ไม่ถูกต้อง" } }
    private val keyAlias="director_${provider.id}"
    private val folder=File(context.noBackupFilesDir,provider.id).apply { mkdirs() }
    private val file=File(folder,if(slot==0) "settings.json" else "settings_${slot+1}.json")
    private fun secret(): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey(keyAlias,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun model(): String = runCatching { JSONObject(file.readText()).optString("model",provider.defaultModel) }.getOrDefault(provider.defaultModel)
    fun key(): String {
        if(!file.exists()) return ""
        val obj=JSONObject(file.readText()); val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,Base64.decode(obj.getString("iv"),Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(obj.getString("key"),Base64.NO_WRAP)),Charsets.UTF_8)
    }
    fun hasSaved(): Boolean = file.exists()
    fun hasKey(): Boolean = runCatching { key().isNotBlank() }.getOrDefault(false)
    fun save(key: String,model: String) {
        require(key.trim().length>=20 && key.none { it.isWhitespace() }) { "ตรวจ API Key อีกครั้ง" }
        require(if(provider==StoryProvider.GEMINI) Regex("gemini-[a-zA-Z0-9.-]+").matches(model) else model in GroqClient.MODELS) { "ชื่อโมเดลไม่ถูกต้อง" }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,secret())
        val obj=JSONObject().put("model",model).put("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
            .put("key",Base64.encodeToString(cipher.doFinal(key.trim().toByteArray(Charsets.UTF_8)),Base64.NO_WRAP))
        GeminiStoryFiles.write(file,obj)
    }
    fun clear() { AtomicFile(file).delete() }
    companion object {
        const val DEFAULT_MODEL="gemini-3.5-flash-lite"
        fun configured(context: Context): List<Pair<Int,String>> = (0..4).mapNotNull { i ->
            val entry=GeminiSettings(context,StoryProvider.GEMINI,i)
            if(!entry.hasSaved()) null else {
                val value=runCatching { entry.key() }.getOrElse { throw IllegalStateException("อ่านคีย์ Gemini ช่อง ${i+1} ไม่ได้ • กรุณาตรวจบนเครื่อง") }
                require(value.isNotBlank()) { "คีย์ Gemini ช่อง ${i+1} ว่าง • กรุณาตรวจบนเครื่อง" }
                i+1 to value
            }
        }
        fun firstModel(context: Context): String {
            val saved=context.getSharedPreferences("gemini_key_pool",Context.MODE_PRIVATE).getString("model",null)
            if(!saved.isNullOrBlank()) return saved
            val index=configured(context).firstOrNull()?.first?.minus(1) ?: 0
            return GeminiSettings(context,StoryProvider.GEMINI,index).model()
        }
    }
}

internal object GeminiStoryFiles {
    // AtomicFile does not provide mutual exclusion; openRead can remove an in-flight .new file.
    @Synchronized fun write(file: File,obj: JSONObject) {
        file.parentFile!!.mkdirs(); val atomic=AtomicFile(file); val stream=atomic.startWrite()
        try { stream.write(obj.toString(2).toByteArray(Charsets.UTF_8)); atomic.finishWrite(stream) }
        catch(e: Exception) { atomic.failWrite(stream); throw e }
    }
    @Synchronized fun read(file: File): JSONObject = JSONObject(AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() })
}
