package dev.alsatianconsulting.phoneintegrity.export

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayInputStream
import java.io.File

object ZipExporter {
    fun writeEncrypted(output: File, files: Map<String, ByteArray>, password: String) {
        require(password.isNotBlank()) { "Export password is required" }
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        ZipFile(output, password.toCharArray()).use { zip ->
            files.toSortedMap().forEach { (name, bytes) ->
                val parameters = ZipParameters().apply {
                    fileNameInZip = name
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
                zip.addStream(ByteArrayInputStream(bytes), parameters)
            }
        }
    }
}
