package com.pixelglory.auto

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.*

/** Screenshot-only inner-grid detector. Independent from palette calibration and drawing. */
object CanvasDetector {
    data class Bar(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        override fun toString() = "($left,$top)-($right,$bottom) ${width}x${height}"
    }
    data class Result(
        val bounds: RectF, val width: Float, val height: Float, val aspectError: Float,
        val gridSize: Int, val periodX: Float, val periodY: Float,
        val score16: Float, val score32: Float, val score64: Float, val score128: Float,
        val bottomBar: Bar, val rightBar: Bar
    )
    class DetectionException(message: String, val debug: String) : IllegalArgumentException(message)

    private data class Component(val l:Int,val t:Int,val r:Int,val b:Int,val area:Int) {
        val w get()=r-l+1; val h get()=b-t+1
        fun bar()=Bar(l,t,r+1,b+1)
    }

    fun detect(bitmap: Bitmap): Result {
        val w=bitmap.width; val h=bitmap.height
        if(w<500||h<250) throw DetectionException("Screenshot terlalu kecil.","Bitmap ${w}x$h")
        val scale=w/2576f
        val pix=IntArray(w*h); bitmap.getPixels(pix,0,w,0,0,w,h)
        fun yellow(c:Int):Boolean { val r=(c ushr 16) and 255; val g=(c ushr 8) and 255; val b=c and 255; return r>230&&g in 170..215&&b<80 }

        // Connected components of the specific yellow UI color. Four-neighbour connectivity avoids diagonal noise merges.
        val seen=ByteArray(w*h); val queue=IntArray(w*h)
        val comps=ArrayList<Component>()
        for(i in pix.indices){
            if(seen[i].toInt()!=0||!yellow(pix[i])) continue
            var head=0; var tail=0
            if(tail>=queue.size) continue
            queue[tail++]=i; seen[i]=1
            var l=w;var t=h;var r=0;var b=0;var area=0
            while(head<tail){
                val p=queue[head++]; val x=p%w; val y=p/w; area++
                if(x<l)l=x;if(x>r)r=x;if(y<t)t=y;if(y>b)b=y
                if(x>0){val q=p-1;if(seen[q].toInt()==0&&yellow(pix[q])){seen[q]=1;queue[tail++]=q}}
                if(x+1<w){val q=p+1;if(seen[q].toInt()==0&&yellow(pix[q])){seen[q]=1;queue[tail++]=q}}
                if(y>0){val q=p-w;if(seen[q].toInt()==0&&yellow(pix[q])){seen[q]=1;queue[tail++]=q}}
                if(y+1<h){val q=p+w;if(seen[q].toInt()==0&&yellow(pix[q])){seen[q]=1;queue[tail++]=q}}
            }
            val c=Component(l,t,r,b,area)
            if(c.area>=max(20,(18*scale*scale).toInt())) comps.add(c)
        }
        val minLong=max(60,(100*scale).toInt())
        val bottom=comps.filter{it.w>=minLong&&it.w>8*it.h&&it.t>h*0.5}.maxByOrNull{it.area}
        val right=comps.filter{it.h>=minLong&&it.h>8*it.w&&it.l>w*0.5&&it.l<w*0.75}.maxByOrNull{it.area}
        if(bottom==null||right==null){
            val list=comps.sortedByDescending{it.area}.take(12).joinToString("\n"){ "yellow ${it.bar()} area=${it.area}" }
            throw DetectionException("Bar kuning tidak ditemukan. Gunakan penandaan canvas manual.","Screenshot ${w}x$h; bottomBar=${bottom?.bar()}; rightBar=${right?.bar()}\nKomponen kandidat:\n$list")
        }
        val bb=bottom.bar(); val rb=right.bar()
        val barInfo="Screenshot ${w}x$h\nbottomBar=$bb\nrightBar=$rb"
        val mismatch=abs(bb.width-rb.height).toFloat()/max(bb.width,rb.height)
        if(mismatch>=.02f) throw DetectionException("Panjang bar bawah dan kanan tidak sama.",barInfo)

        // Geometry measured on the Large Road Sign layout at 100% zoom: both full-length
        // scroll bars have a fixed relation to the outer grid lines. Scales with bar length.
        val barLength=(bb.width+rb.height)/2f
        val k=barLength/699.5f
        val side=715f*k
        val centerX=(bb.left+bb.right)/2f-1.3f*k
        val centerY=(rb.top+rb.bottom)/2f-6.5f*k
        val left=centerX-side/2f; val top=centerY-side/2f
        val rightX=left+side; val bottomY=top+side
        val gapRight=(rb.left-rightX)/k; val gapBottom=(bb.top-bottomY)/k
        if(left<0f||top<0f||rightX>w||bottomY>h||gapRight !in 12f..34f||gapBottom !in 18f..40f)
            throw DetectionException("Posisi bar tidak sesuai layar gambar pada zoom 100%.",
                "$barInfo\ngapRight=$gapRight gapBottom=$gapBottom")

        // Mean brightness per column and per row inside the canvas.
        val xa=left.toInt()+4; val xb=rightX.toInt()-4; val ya=top.toInt()+4; val yb=bottomY.toInt()-4
        val xProfile=DoubleArray(xb-xa); val yProfile=DoubleArray(yb-ya)
        for(y in ya until yb) for(x in xa until xb){
            val c=pix[y*w+x]
            val v=(((c ushr 16) and 255)*299+((c ushr 8) and 255)*587+(c and 255)*114)/1000.0
            xProfile[x-xa]+=v/(yb-ya); yProfile[y-ya]+=v/(xb-xa)
        }
        // Amplitude of the periodic grid lines at period side/N (+/-1%), local mean removed.
        fun amplitude(a:DoubleArray,period:Double):Double {
            val radius=(10*k).roundToInt().coerceAtLeast(5)
            val prefix=DoubleArray(a.size+1); for(i in a.indices)prefix[i+1]=prefix[i]+a[i]
            val d=DoubleArray(a.size){i->val lo=max(0,i-radius);val hi=min(a.size,i+radius+1);a[i]-(prefix[hi]-prefix[lo])/(hi-lo)}
            var best=0.0
            for(step in -10..10){
                val p=period*(1.0+step*.001); var cs=0.0; var sn=0.0
                for(i in d.indices){val angle=2.0*PI*i/p; cs+=d[i]*cos(angle); sn+=d[i]*sin(angle)}
                best=max(best,2.0*hypot(cs,sn)/d.size)
            }
            return best
        }
        val sizes=intArrayOf(16,32,64,128)
        val scores=FloatArray(sizes.size){i->
            val period=side.toDouble()/sizes[i]
            ((amplitude(xProfile,period)+amplitude(yProfile,period))/2.0).toFloat()
        }
        val scoreText=sizes.indices.joinToString("\n"){"N=${sizes[it]}: score=${"%.3f".format(scores[it])}"}
        // Thin lines also produce harmonics at 2N, so take the smallest N that is
        // close to the strongest one instead of blindly taking the maximum.
        val strongest=scores.maxOrNull()!!
        val pick=scores.indexOfFirst{it>=strongest*.35f}
        var noise=0f; for(i in 0 until pick) noise=max(noise,scores[i])
        if(strongest<.6f||scores[pick]<noise*4f)
            throw DetectionException("Ukuran grid belum bisa dibedakan dengan yakin.","$barInfo\n$scoreText")
        val n=sizes[pick]
        return Result(RectF(left,top,rightX,bottomY),side,side,mismatch,n,side/n,side/n,
            scores[0],scores[1],scores[2],scores[3],bb,rb)
    }
}
