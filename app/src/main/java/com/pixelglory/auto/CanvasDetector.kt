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
    private data class Edge(val position:Float,val strength:Float)
    private data class GridScore(val n:Int,val score:Float,val px:Float,val py:Float)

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
        val bottom=comps.filter{it.w>=minLong&&it.w>8*it.h&&it.t>h*0.35}.maxByOrNull{it.area}
        val right=comps.filter{it.h>=minLong&&it.h>8*it.w&&it.l>w*0.35}.maxByOrNull{it.area}
        if(bottom==null||right==null){
            val list=comps.sortedByDescending{it.area}.take(12).joinToString("\n"){ "yellow ${it.bar()} area=${it.area}" }
            throw DetectionException("Bar kuning tidak ditemukan. Gunakan penandaan canvas manual.","Screenshot ${w}x$h; bottomBar=${bottom?.bar()}; rightBar=${right?.bar()}\nKomponen kandidat:\n$list")
        }

        val lum=FloatArray(w*h)
        for(i in pix.indices){ val c=pix[i]; lum[i]=(((c ushr 16)and 255)*299+((c ushr 8)and 255)*587+(c and 255)*114)/1000f }
        fun rowProfile(xa:Int,xb:Int,ya:Int,yb:Int):FloatArray {
            val out=FloatArray(yb-ya)
            for(y in ya until yb){var s=0f;var n=0;for(x in xa until xb){s+=lum[y*w+x];n++};out[y-ya]=if(n>0)s/n else 0f}
            return out
        }
        fun colProfile(ya:Int,yb:Int,xa:Int,xb:Int):FloatArray {
            val out=FloatArray(xb-xa)
            for(x in xa until xb){var s=0f;var n=0;for(y in ya until yb){s+=lum[y*w+x];n++};out[x-xa]=if(n>0)s/n else 0f}
            return out
        }
        fun strongestEdge(profile:FloatArray, from:Int,to:Int, sign:Int):Edge? {
            val a=max(2,from); val b=min(profile.size-3,to)
            if(b<=a)return null
            var best=-1f;var at=-1
            for(i in a..b){
                val g=abs((profile[i+1]+profile[i+2])*.5f-(profile[i-1]+profile[i-2])*.5f)
                if(g>best){best=g;at=i}
            }
            return if(at>=0) Edge(at.toFloat(),best) else null
        }
        val rangeMin=max(2,(10*scale).roundToInt()); val rangeMax=max(rangeMin+1,(35*scale).roundToInt())
        // Edge profiles span the image; search only in the narrow region adjacent to the matching yellow bar.
        val bottomRows=rowProfile(max(0,bottom.l),min(w,bottom.r+1),0,h)
        val rightCols=colProfile(max(0,right.t),min(h,right.b+1),0,w)
        val edgeR=strongestEdge(rightCols,max(0,right.l-rangeMax),max(1,right.l-rangeMin),1)
        val edgeB=strongestEdge(bottomRows,max(0,bottom.t-rangeMax),max(1,bottom.t-rangeMin),1)
        val edgeL=strongestEdge(colProfile(max(0,bottom.t-rangeMax),min(h,bottom.b+1),0,w),max(0,bottom.l-rangeMax),max(1,bottom.l-rangeMin),-1)
        val edgeT=strongestEdge(rowProfile(max(0,right.l),min(w,right.r+1),0,h),max(0,right.t-rangeMax),max(1,right.t-rangeMin),-1)
        if(edgeR==null||edgeB==null||edgeL==null||edgeT==null){
            throw DetectionException("Tepi canvas tidak ditemukan di sekitar bar kuning.","bottomBar=${bottom.bar()} rightBar=${right.bar()}\nedgeL=$edgeL edgeT=$edgeT edgeR=$edgeR edgeB=$edgeB search=${rangeMin}..${rangeMax}px")
        }
        var left=edgeL.position; var rightX=edgeR.position
        var top=edgeT.position; var bottomY=edgeB.position
        var sideX=rightX-left;var sideY=bottomY-top
        val aspect=abs(sideX-sideY)/max(sideX,sideY)
        if(sideX<=0||sideY<=0||aspect>=.02f){
            throw DetectionException("Canvas tidak hampir persegi (batas toleransi 2%).","bottomBar=${bottom.bar()} rightBar=${right.bar()}\nEdges L=${"%.2f".format(left)} T=${"%.2f".format(top)} R=${"%.2f".format(rightX)} B=${"%.2f".format(bottomY)}\nsize=${sideX}x${sideY} aspectError=${aspect*100}%")
        }
        val nValues=intArrayOf(16,32,64,128)
        fun detrend(a:FloatArray):FloatArray {
            val radius=max(2,(10.5f*scale).roundToInt()); val prefix=FloatArray(a.size+1)
            for(i in a.indices)prefix[i+1]=prefix[i]+a[i]
            return FloatArray(a.size){i->val lo=max(0,i-radius);val hi=min(a.size,i+radius+1);a[i]-(prefix[hi]-prefix[lo])/(hi-lo)}
        }
        fun spectralScore(a:FloatArray,period:Float):Float {
            if(period<2f||period>a.size/3f)return 0f
            val d=detrend(a); var mean=0f;for(v in d)mean+=v;mean/=d.size
            var variance=0f;for(v in d){val z=v-mean;variance+=z*z};variance/=d.size
            if(variance<1f)return 0f
            var best=0f
            // Test the requested pitch and the full +/-2% tolerance band.
            for(k in -4..4){val p=period*(1f+k*.005f);var cs=0.0;var sn=0.0
                for(i in d.indices){val ang=2.0*PI*i/p;val v=(d[i]-mean).toDouble();cs+=v*cos(ang);sn+=v*sin(ang)}
                val amp=2.0*hypot(cs,sn)/d.size
                best=max(best,(amp/sqrt(variance.toDouble())).toFloat())
            }
            return best
        }
        // Profiles across the interior, avoiding the yellow controls and outer UI.
        val xprof=rowProfile(max(0,left.toInt()),min(w,rightX.toInt()),max(0,top.toInt()),min(h,bottomY.toInt()))
        val yprof=colProfile(max(0,top.toInt()),min(h,bottomY.toInt()),max(0,left.toInt()),min(w,rightX.toInt()))
        val scores=nValues.map{n->
            val px=sideX/n;val py=sideY/n
            val sx=spectralScore(xprof,py);val sy=spectralScore(yprof,px)
            GridScore(n,(sx+sy)*.5f,px,py)
        }
        val sorted=scores.sortedByDescending{it.score};val best=sorted[0];val runner=sorted[1]
        val scoreText=scores.joinToString("\n"){"N=${it.n}: score=${"%.4f".format(it.score)} pitch=${"%.3f".format(it.px)}x${"%.3f".format(it.py)}"}
        if(best.score<.08f||best.score<runner.score*1.12f){
            throw DetectionException("Ukuran grid belum bisa dibedakan dengan yakin.","bottomBar=${bottom.bar()} rightBar=${right.bar()}\nEdges L=${"%.2f".format(left)} T=${"%.2f".format(top)} R=${"%.2f".format(rightX)} B=${"%.2f".format(bottomY)}\n$scoreText\nPemenang tidak cukup jelas (minimum 8%, margin 12%).")
        }
        // Refine each edge against the nearest strong grid-line peak (within 2 px), then recheck square geometry.
        fun refine(profile:FloatArray, origin:Float, edge:Float):Float {
            val idx=edge.roundToInt().coerceIn(2,profile.size-3);var bestIdx=idx;var bestVal=Float.NEGATIVE_INFINITY
            for(i in max(2,idx-2)..min(profile.size-3,idx+2)){
                val v=profile[i]-(profile[i-1]+profile[i+1])*.5f
                if(v>bestVal){bestVal=v;bestIdx=i}
            }
            return origin+bestIdx
        }
        // Local profiles for edge refinement retain the bar-aligned search origin.
        val leftProfile=colProfile(max(0,bottom.t-rangeMax),min(h,bottom.b+1),max(0,bottom.l-rangeMax),min(w,bottom.l+rangeMin+1))
        val topProfile=rowProfile(max(0,right.l-rangeMax),min(w,right.r+1),max(0,right.t-rangeMax),min(h,right.t+rangeMin+1))
        val refinedL=refine(leftProfile,(bottom.l-rangeMax).toFloat(),left-(bottom.l-rangeMax))
        val refinedT=refine(topProfile,(right.t-rangeMax).toFloat(),top-(right.t-rangeMax))
        val refinedR=refine(rightCols,0f,rightX);val refinedB=refine(bottomRows,0f,bottomY)
        left=refinedL;top=refinedT;rightX=refinedR;bottomY=refinedB
        sideX=rightX-left;sideY=bottomY-top
        val finalAspect=abs(sideX-sideY)/max(sideX,sideY)
        if(finalAspect>=.02f) throw DetectionException("Penyelarasan tepi dengan garis grid membuat canvas tidak persegi.","refined=($left,$top)-($rightX,$bottomY) aspect=${finalAspect*100}%\n$scoreText")
        val chosen=scores.first{it.n==best.n}
        return Result(RectF(left,top,rightX,bottomY),sideX,sideY,finalAspect,best.n,chosen.px,chosen.py,
            scores.first{it.n==16}.score,scores.first{it.n==32}.score,scores.first{it.n==64}.score,scores.first{it.n==128}.score,bottom.bar(),right.bar())
    }
}
