package com.asterion.astra.sound

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import com.asterion.art.creation.ExecutionSignal
import com.asterion.sound.WaveReference
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

internal data class AudioEvidence(val codec: String,val rate:Int,val channels:Int,val frames:Long,val peak:Double,val rms:Double) {
    val seconds get()=frames.toDouble()/rate
}

/** Native streaming decode of real selected audio. No lossy rewrite, no identity-learning claim. */
internal object AudioInspection {
    fun inspect(file:File,signal:ExecutionSignal):AudioEvidence {
        require(file.isFile)
        val riff=file.inputStream().use{it.readNBytes(4).decodeToString()=="RIFF"}
        if(riff) {
            val wave=runCatching{WaveReference.inspect(file)}.getOrNull()
            if(wave!=null) return AudioEvidence("PCM WAV",Math.toIntExact(wave.sampleRate),wave.channels,wave.frames,wave.peak,wave.rms)
        }
        val extractor=MediaExtractor()
        var decoder:MediaCodec?=null
        try {
            extractor.setDataSource(file.absolutePath)
            val index=(0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
            }?:error("No decodable audio track")
            extractor.selectTrack(index)
            val input=extractor.getTrackFormat(index)
            val mime=checkNotNull(input.getString(MediaFormat.KEY_MIME))
            val codec=MediaCodec.createDecoderByType(mime).also{decoder=it}
            codec.configure(input,null,null,0);codec.start()
            var fed=false;var done=false
            var rate=input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels=input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding=AudioFormat.ENCODING_PCM_16BIT
            var count=0L;var sum=0.0;var peak=0.0
            val info=MediaCodec.BufferInfo()
            var progress=SystemClock.elapsedRealtime()
            while(!done) {
                signal.check()
                if(!fed) {
                    val slot=codec.dequeueInputBuffer(10000)
                    if(slot>=0) {
                        val buffer=checkNotNull(codec.getInputBuffer(slot));buffer.clear()
                        val size=extractor.readSampleData(buffer,0)
                        if(size<0){codec.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);fed=true}
                        else{codec.queueInputBuffer(slot,0,size,extractor.sampleTime,0);extractor.advance()}
                        progress=SystemClock.elapsedRealtime()
                    }
                }
                when(val output=codec.dequeueOutputBuffer(info,10000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format=codec.outputFormat
                        val newRate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val newChannels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        require(count==0L || (newRate==rate&&newChannels==channels)){"Audio format changed during decode"}
                        rate=newRate;channels=newChannels
                        encoding=if(format.containsKey(MediaFormat.KEY_PCM_ENCODING))format.getInteger(MediaFormat.KEY_PCM_ENCODING)else AudioFormat.ENCODING_PCM_16BIT
                        progress=SystemClock.elapsedRealtime()
                    }
                    else -> if(output>=0) {
                        try {
                            if(info.size>0) {
                                val buffer=checkNotNull(codec.getOutputBuffer(output)).duplicate().order(ByteOrder.LITTLE_ENDIAN)
                                buffer.position(info.offset);buffer.limit(info.offset+info.size)
                                val width=when(encoding){
                                    AudioFormat.ENCODING_PCM_16BIT->2
                                    AudioFormat.ENCODING_PCM_FLOAT->4
                                    AudioFormat.ENCODING_PCM_8BIT->1
                                    else->error("Unsupported native PCM output encoding $encoding")
                                }
                                require(info.size%width==0)
                                while(buffer.remaining()>=width) {
                                    val value=when(encoding){
                                        AudioFormat.ENCODING_PCM_16BIT->buffer.short.toDouble()/32768
                                        AudioFormat.ENCODING_PCM_FLOAT->buffer.float.toDouble()
                                        else->((buffer.get().toInt() and 255)-128).toDouble()/128
                                    }
                                    require(value.isFinite()){"Non-finite PCM sample"}
                                    count++;sum+=value*value;peak=maxOf(peak,abs(value))
                                }
                            }
                            done=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                        }finally{codec.releaseOutputBuffer(output,false)}
                        progress=SystemClock.elapsedRealtime()
                    }
                }
                check(SystemClock.elapsedRealtime()-progress<15000){"Audio decoder stopped making progress"}
            }
            require(rate>0&&channels>0&&count>0&&count%channels==0L)
            return AudioEvidence(mime,rate,channels,count/channels,peak,sqrt(sum/count))
        }finally{
            decoder?.let{runCatching{it.stop()};it.release()};extractor.release()
        }
    }
}
