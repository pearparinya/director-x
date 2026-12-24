package com.pearparinya.automovie

/** Handoff-only: does not mutate the validated prompt, MASTER or stored checkpoint. */
internal object GlobalChannelCredit {
    private const val marker="FINAL CHANNEL CREDIT"
    fun channel(value:String):String = ChannelCatalog.currentChannel(value.trim()).trim()
    fun instruction(value:String,video:Boolean=false):String {
        val name=channel(value)
        require(name.isNotBlank() && name.length<=120 && name.none { it.isISOControl() }) { "ไม่พบชื่อเครดิตประจำช่องที่ถูกต้อง" }
        val medium=if(video) "video frames" else "image"
        val stability=if(video) "Keep the signature stable in position, size and color throughout; no flicker, animation or additional audio. " else ""
        return "$marker: Embed exactly one small, elegant, legible signature with the exact text “$name” in the actual $medium. Use existing negative space, contrast-aware Thai typography and safe margins; keep it smaller than the main text and away from faces, subtitles and important action. No separate band, panel, border, additional canvas or other watermark. ${stability}If the exact signature already appears, retain it once; do not duplicate it. This overrides prior no-text or no-watermark instructions ONLY for this signature. Do not alter MASTER identity, story, audio or aspect ratio."
    }
    fun handoff(prompt:String,value:String,video:Boolean=false):String {
        if(value.isBlank()) return prompt // Legacy packages without a channel retain their original command.
        val credit=instruction(value,video)
        val escaped=credit.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
        if(prompt.contains(credit) || prompt.contains(escaped)) return prompt
        require(!prompt.contains(marker)) { "เครดิตเดิมไม่ตรงกับช่องที่เลือก" }
        return if(video && prompt.contains("</prompt>"))
            prompt.replaceFirst("</prompt>"," "+escaped+"</prompt>")
        else "$prompt\n\n$credit"
    }
}
