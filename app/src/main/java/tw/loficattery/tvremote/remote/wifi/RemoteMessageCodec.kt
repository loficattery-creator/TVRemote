package tw.loficattery.tvremote.remote.wifi

import java.io.ByteArrayOutputStream

/** Minimal protobuf wire codec for Android TV Remote v2 messages used by the command channel. */
object RemoteMessageCodec {
    const val FEATURE_PING = 1
    const val FEATURE_KEY = 2
    const val FEATURE_IME = 4
    const val FEATURE_POWER = 32
    const val FEATURE_VOLUME = 64
    const val SUPPORTED_FEATURES = FEATURE_PING or FEATURE_KEY or FEATURE_IME or FEATURE_POWER or FEATURE_VOLUME

    enum class Direction(val wire: Int) { UNKNOWN(0), START_LONG(1), END_LONG(2), SHORT(3) }
    enum class Key(val code: Int) {
        HOME(3), BACK(4), DPAD_UP(19), DPAD_DOWN(20), DPAD_LEFT(21), DPAD_RIGHT(22), DPAD_CENTER(23),
        VOLUME_UP(24), VOLUME_DOWN(25), POWER(26), ENTER(66), MENU(82),
        MEDIA_PLAY_PAUSE(85), MEDIA_STOP(86), MEDIA_NEXT(87), MEDIA_PREVIOUS(88),
        MEDIA_REWIND(89), MEDIA_FAST_FORWARD(90), MEDIA_PLAY(126), MEDIA_PAUSE(127), VOLUME_MUTE(164)
    }
    data class Volume(val max: Int, val level: Int, val muted: Boolean)
    data class Incoming(val configureFeatures: Int? = null, val setActive: Int? = null,
                        val started: Boolean? = null, val pingValue: Int? = null, val volume: Volume? = null,
                        val imeCounter: Int? = null, val imeFieldCounter: Int? = null)

    fun configureResponse(features: Int): ByteArray {
        val device = message { int32(3, 1); string(4, "1"); string(5, "tw.loficattery.tvremote"); string(6, "1.0.0") }
        val cfg = message { int32(1, features); bytes(2, device) }
        return message { bytes(1, cfg) }
    }
    fun setActiveResponse(features: Int): ByteArray {
        val active = message { int32(1, features) }
        return message { bytes(2, active) }
    }
    fun keyCommand(key: Key, direction: Direction = Direction.SHORT): ByteArray {
        val inject = message { int32(1, key.code); int32(2, direction.wire) }
        return message { bytes(10, inject) }
    }
    fun pingResponse(value: Int): ByteArray {
        val response = message { int32(1, value) }
        return message { bytes(9, response) }
    }

    /** Android TV Remote v2 IME batch edit. Text is committed after the current cursor. */
    fun textInput(text: String, imeCounter: Int, fieldCounter: Int): ByteArray {
        require(text.isNotEmpty()) { "輸入文字不可為空" }
        val cursor = text.codePointCount(0, text.length)
        val imeObject = message { int32(1, cursor); int32(2, cursor); string(3, text) }
        val editInfo = message { int32(1, 1); bytes(2, imeObject) }
        val batch = message { int32(1, imeCounter); int32(2, fieldCounter); bytes(3, editInfo) }
        return message { bytes(21, batch) }
    }

    fun parse(payload: ByteArray): Incoming {
        var cfg: Int? = null; var active: Int? = null; var started: Boolean? = null
        var ping: Int? = null; var volume: Volume? = null
        var imeCounter: Int? = null; var imeFieldCounter: Int? = null
        val r = Reader(payload)
        while (!r.done()) {
            val tag = r.varint().toInt(); val field = tag ushr 3; val wire = tag and 7
            if (field !in setOf(1, 2, 8, 20, 21, 22, 40, 50) || wire != 2) { r.skip(wire); continue }
            val n = Reader(r.bytes())
            when (field) {
                1 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7; if(f==1&&w==0) cfg=n.varint().toInt() else n.skip(w) }
                2 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7; if(f==1&&w==0) active=n.varint().toInt() else n.skip(w) }
                8 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7; if(f==1&&w==0) ping=n.varint().toInt() else n.skip(w) }
                20 -> while (!n.done()) {
                    val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7
                    if (w == 2 && f == 1) {
                        val app = Reader(n.bytes())
                        while (!app.done()) { val at=app.varint().toInt(); val af=at ushr 3; val aw=at and 7
                            if (af == 1 && aw == 0) imeCounter=app.varint().toInt() else app.skip(aw)
                        }
                    } else if (w == 2 && f == 2) {
                        val status = Reader(n.bytes())
                        while (!status.done()) { val st=status.varint().toInt(); val sf=st ushr 3; val sw=st and 7
                            if (sf == 1 && sw == 0) imeFieldCounter=status.varint().toInt() else status.skip(sw)
                        }
                    } else n.skip(w)
                }
                21 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7
                    if (w == 0 && f == 1) imeCounter=n.varint().toInt()
                    else if (w == 0 && f == 2) imeFieldCounter=n.varint().toInt()
                    else n.skip(w)
                }
                22 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7
                    if (w == 2 && f == 2) { val status=Reader(n.bytes()); while(!status.done()) { val st=status.varint().toInt(); val sf=st ushr 3; val sw=st and 7
                        if(sf==1&&sw==0) imeFieldCounter=status.varint().toInt() else status.skip(sw)
                    } } else n.skip(w)
                }
                40 -> while (!n.done()) { val t=n.varint().toInt(); val f=t ushr 3; val w=t and 7; if(f==1&&w==0) started=n.varint().toInt()!=0 else n.skip(w) }
                50 -> { var max=0; var level=0; var muted=false
                    while(!n.done()){val t=n.varint().toInt();val f=t ushr 3;val w=t and 7
                        if(w==0){val v=n.varint().toInt();when(f){6->max=v;7->level=v;8->muted=v!=0}}else n.skip(w)}
                    volume=Volume(max,level,muted)
                }
            }
        }
        return Incoming(cfg, active, started, ping, volume, imeCounter, imeFieldCounter)
    }

    private class Writer {
        private val out=ByteArrayOutputStream()
        fun varint(value:Long){var v=value;while(v and -128L!=0L){out.write(((v and 0x7f) or 0x80).toInt());v=v ushr 7};out.write(v.toInt())}
        fun int32(field:Int,value:Int){varint((field shl 3).toLong());varint(value.toLong() and 0xffffffffL)}
        fun string(field:Int,value:String)=bytes(field,value.toByteArray(Charsets.UTF_8))
        fun bytes(field:Int,value:ByteArray){varint(((field shl 3) or 2).toLong());varint(value.size.toLong());out.write(value)}
        fun result()=out.toByteArray()
    }
    private class Reader(private val data:ByteArray){private var pos=0;fun done()=pos>=data.size
        fun varint():Long{var result=0L;var shift=0;while(pos<data.size&&shift<64){val b=data[pos++].toInt() and 255;result=result or ((b and 127).toLong() shl shift);if(b and 128==0)return result;shift+=7};throw IllegalArgumentException("Malformed protobuf varint")}
        fun bytes():ByteArray{val len=varint().toInt();require(len>=0&&len<=data.size-pos);return data.copyOfRange(pos,pos+len).also{pos+=len}}
        fun skip(wire:Int){when(wire){0->varint();1->advance(8);2->{val n=varint().toInt();require(n>=0);advance(n)};5->advance(4);else->throw IllegalArgumentException("Unsupported protobuf wire type: $wire")}}
        private fun advance(n:Int){require(n>=0&&n<=data.size-pos);pos+=n}
    }
    private fun message(block:Writer.()->Unit)=Writer().apply(block).result()
}
