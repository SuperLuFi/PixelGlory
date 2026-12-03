package com.pixelglory.auto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min

/** Visual Extended256 grid guide. Drag to move; bottom controls nudge/scale in 1 px steps. */
class PaletteFrameView(
    context: Context,
    private var originX: Float,
    private var originY: Float,
    private var pitchX: Float,
    private val onSave: (Float, Float, Float, Float) -> Unit,
    private val onCancel: () -> Unit
) : View(context) {
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xCC22D3EE.toInt(); style=Paint.Style.STROKE; strokeWidth=1.5f*d }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xFFFFFFFF.toInt(); textSize=9f*d; setShadowLayer(2f*d,0f,0f,0xFF000000.toInt()) }
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xDD111827.toInt() }
    private var downX=0f; private var downY=0f; private var moved=false
    private val pitchY get() = pitchX*1.174f
    private fun rowCol(i:Int):Pair<Int,Int> {
        if(i<245) return (i%35)/7 to ((i/35)*7 + (i%35)%7)
        var n=i-245; val counts=intArrayOf(3,2,2,2,2)
        for(c in counts.indices){ if(n<counts[c]) return c to (49+n); n-=counts[c] }
        return 4 to 51
    }
    override fun onDraw(c:Canvas) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val localOriginX = originX - loc[0].toFloat()
        val localOriginY = originY - loc[1].toFloat()
        c.drawColor(0x66000000)
        // Page boundaries every seven palette rows; final PC page is the short tail.
        for(page in 0..7) {
            val y=localOriginY + page*7*pitchY - pitchY*.35f
            c.drawLine(localOriginX-pitchX*.6f,y,localOriginX+4*pitchX+pitchX*.6f,y,line)
            c.drawText("PAGE ${page+1}",localOriginX+4*pitchX+8*d,y-3*d,label)
        }
        val r=Path()
        for(i in 0..255){
            val (col,row)=rowCol(i)
            val x=localOriginX+col*pitchX
            val y=localOriginY+row*pitchY+(if(col==1||col==3)pitchY*.5f else 0f)
            val rad=pitchX*.63f
            r.reset()
            for(k in 0..5){ val a=Math.PI/3*k; val px=x+rad*kotlin.math.cos(a).toFloat(); val py=y+rad*kotlin.math.sin(a).toFloat(); if(k==0)r.moveTo(px,py) else r.lineTo(px,py) }
            r.close(); c.drawPath(r,line)
            if(pitchX>30) c.drawText(i.toString(),x-5*d,y+3*d,label)
        }
        c.drawRect(8*d,height-58*d,width-8*d,height-8*d,panel)
        c.drawText("Geser kerangka: tombol panah 1 px · ukuran: − / + 0,1 px",16*d,height-39*d,label)
        c.drawText("pitchX ${"%.1f".format(pitchX)} px · pitchY ${"%.1f".format(pitchY)} px · 8 halaman",16*d,height-17*d,label)
        val btnW=30*d; val y=height-38*d
        listOf("X","OK","+","−","↓","↑","→","←").forEachIndexed { idx,t -> c.drawText(t,width-(idx+1)*btnW+7*d,y,label) }
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{downX=e.rawX;downY=e.rawY;moved=false;return true}
            MotionEvent.ACTION_MOVE->{val dx=e.rawX-downX;val dy=e.rawY-downY;if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>2)moved=true;if(moved){originX+=dx;originY+=dy;downX=e.rawX;downY=e.rawY;invalidate()};return true}
            MotionEvent.ACTION_UP->{
                if(!moved && e.y>height-58*d){
                    val idx=((width-e.x)/(30*d)).toInt()
                    when(idx){
                        0->onCancel()
                        1->onSave(originX,originY,pitchX,pitchX*1.174f)
                        2->pitchX=min(300f,pitchX+0.1f)
                        3->pitchX=max(12f,pitchX-0.1f)
                        4->originY+=1f
                        5->originY-=1f
                        6->originX+=1f
                        7->originX-=1f
                    }
                    invalidate()
                }
                return true
            }
        };return true
    }
}
