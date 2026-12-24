package com.pearparinya.automovie

import java.text.Normalizer

/** OCR observations are not proof of text absence. Ambiguous or conflicting results are blocked. */
internal object CreditTextAudit {
    enum class Status { PRESENT, NOT_FOUND, CONFLICT, UNREADABLE }
    private fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFC)
        .lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() || Character.getType(it)==Character.NON_SPACING_MARK.toInt() || Character.getType(it)==Character.COMBINING_SPACING_MARK.toInt() }
    private fun count(text:String,needle:String):Int {
        if(needle.isEmpty()) return 0
        var n=0; var start=0
        while(true) { val i=text.indexOf(needle,start); if(i<0) return n; n++; start=i+needle.length }
    }
    fun assess(text:String,channel:String):Status {
        val expected=normalize(GlobalChannelCredit.channel(channel))
        if(expected.isEmpty() || channel.any { it.isLetter() && it !in 'ก'..'๙' && it !in 'a'..'z' && it !in 'A'..'Z' }) return Status.UNREADABLE
        val contents=normalize(text)
        val matches=count(contents,expected)
        val other=listOf(SocialPostContract.brandCredit,ChannelCatalog.channel).map(::normalize)
            .any { it!=expected && contents.contains(it) }
        if(other || matches>1) return Status.CONFLICT
        val lines=text.lineSequence().map(::normalize).filter { it.isNotEmpty() }.toList()
        // A credit must be a complete line (OCR may wrap it across consecutive lines).
        // A substring in a longer misspelled signature is not the correct name.
        val exactLine=lines.indices.any { start ->
            var joined=""
            (start until minOf(lines.size,start+3)).any { end ->
                joined+=lines[end]
                joined==expected
            }
        }
        val nearMiss=expected.length>=5 && lines.any { line ->
            line!=expected && line.length in (expected.length-2)..(expected.length+2) &&
                distance(line,expected)<=(if(expected.length>=10) 2 else 1)
        }
        if(nearMiss) return Status.CONFLICT
        if(matches==1) return if(exactLine) Status.PRESENT else Status.CONFLICT
        return Status.NOT_FOUND
    }
    private fun distance(a:String,b:String):Int {
        var row=IntArray(b.length+1) { it }
        for(i in a.indices) {
            val next=IntArray(b.length+1)
            next[0]=i+1
            for(j in b.indices) next[j+1]=minOf(next[j]+1,row[j+1]+1,row[j]+if(a[i]==b[j]) 0 else 1)
            row=next
        }
        return row.last()
    }
    fun combine(statuses:List<Status>):Status {
        require(statuses.isNotEmpty())
        if(statuses.any { it==Status.CONFLICT }) return Status.CONFLICT
        if(statuses.any { it==Status.UNREADABLE }) return Status.UNREADABLE
        if(statuses.all { it==Status.PRESENT }) return Status.PRESENT
        if(statuses.all { it==Status.NOT_FOUND }) return Status.NOT_FOUND
        return Status.CONFLICT
    }
}
