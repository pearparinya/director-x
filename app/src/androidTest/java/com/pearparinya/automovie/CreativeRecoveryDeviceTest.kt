package com.pearparinya.automovie

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID
import java.io.File

/** Run the two phases in different processes against the signed build. No API key. */
class CreativeRecoveryDeviceTest {
    @Test fun resumePendingReview() {
        val args=InstrumentationRegistry.getArguments()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.fromString(args.getString("fixture") ?: UUID.randomUUID().toString())
        val dir=File(context.noBackupFilesDir,"test-creative-$id")
        val line="พรุ่งนี้ค่อยกลับได้ไหม"
        var paused=false
        val verify=args.getString("phase")=="creativeVerify"
        val fake=object:CreativeTransport {
            override fun routes()=listOf("writer","critic").map { CreativeTransport.Route(it,it) }
            override fun pause(provider:String,millis:Long)=Unit
            override fun request(route:CreativeTransport.Route,prompt:String,schema:JSONObject):JSONObject {
                if(route.provider=="writer") {
                    assertFalse("Must reuse the writer after force-stop",verify)
                    paused=true
                    return JSONObject().put("text",line)
                }
                assertTrue(prompt.contains(line))
                return JSONObject().put("blocking",false).put("evidence",line).put("reason","ลูกขอให้พ่อพักต่อ")
                    .put("dependencies","คำถามสุดท้าย").put("memory","พ่อยังไม่กลับ").put("suggestion","")
            }
        }
        fun execute()=CreativeDirector(dir,fake,{paused},{}).create("post","ครอบครัว",CreativeContract.strings("text")) {}
        if(!verify) {
            assertTrue(runCatching { execute() }.exceptionOrNull() is java.util.concurrent.CancellationException)
            if(args.getString("phase")=="creativeSeed") return
        }
        paused=false
        assertEquals(line,execute().getString("text"))
        dir.deleteRecursively()
    }
}
