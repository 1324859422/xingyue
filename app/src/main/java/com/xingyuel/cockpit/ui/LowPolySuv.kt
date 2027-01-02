package com.xingyuel.cockpit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.*

/** Solid three-quarter orthographic model. The camera stays above the beltline.
 * Convex layers are authored in draw order, so no per-frame face sorting is needed. */
private class SuvMesh {
    class Panel(val color: Color, val points: FloatArray, val side: Int, val end: Int)
    val panels = ArrayList<Panel>()
    val path = Path()
    private val ice = Color(0xffcddce6)
    private val white = Color(0xfff6fbff)
    private val trim = Color(0xff465c72)
    private val rubber = Color(0xff101925)
    private val glass = Color(0xff1d344c)
    private val chrome = Color(0xff92abc0)
    private fun face(c: Color, vararg xyz: Float, side: Int = 0, end: Int = 0) {
        panels.add(Panel(c,xyz,side,end))
    }
    private fun layer(lo: Float, hi: Float, a: Float, b: Float, w: Float,
                      c: Float, d: Float, v: Float, paint: Color, cap: Color, roof: Color) {
        for (i in intArrayOf(-1,1)) {
            face(paint,a,lo,i*w,b,lo,i*w,d,hi,i*v,c,hi,i*v,side=i)
            val x = if (i<0) a else b
            val t = if (i<0) c else d
            face(cap,x,lo,-w,x,lo,w,t,hi,v,t,hi,-v,end=i)
        }
        face(roof,c,hi,-v,d,hi,-v,d,hi,v,c,hi,v)
    }
    init {
        layer(.19f,.37f,-2.26f,2.26f,.85f,-2.35f,2.34f,.93f,rubber,trim,trim)
        layer(.37f,.89f,-2.35f,2.34f,.93f,-2.35f,2.34f,.93f,ice,ice,white)
        layer(.89f,1.06f,-2.35f,2.34f,.93f,-2.19f,2.23f,.89f,white,chrome,white)
        for (i in intArrayOf(-1,1)) {
            val z = .932f*i
            fun flank(color: Color,x: Float,y: Float,r: Float,h: Float) =
                face(color,x,y,z,r,y,z,r,h,z,x,h,z,side=i)
            flank(trim,-1.04f,.37f,1.04f,.41f)
            flank(chrome,-.03f,.41f,-.016f,.89f)
            for (x in floatArrayOf(-.31f,.84f)) flank(trim,x,.82f,x+.19f,.85f)
            fun fascia(color: Color, x: Float, y: Float, h: Float, l: Float, r: Float) =
                face(color,x,y,l,x,y,r,x,h,r,x,h,l,end=if (x<0) -1 else 1)
            fascia(Color(0xffcaffff),-2.36f,.75f,.86f,i*.52f,i*.90f)
            fascia(rubber,-2.36f,.43f,.62f,i*.65f,i*.83f)
            fascia(Color(0xffff455a),2.35f,.73f,.86f,i*.55f,i*.91f)
            for (x in floatArrayOf(-1.48f,1.48f)) {
                fun disc(radius: Float, color: Color, count: Int = 18) {
                    val ring = FloatArray(count*3)
                    repeat(count) { k ->
                        val angle = 2*PI*k/count
                        ring[3*k] = x+radius*cos(angle).toFloat()
                        ring[3*k+1] = .39f+radius*sin(angle).toFloat()
                        ring[3*k+2] = z
                    }
                    face(color,*ring,side=i)
                }
                disc(.432f,trim)
                disc(.399f,rubber)
                disc(.286f,chrome)
                disc(.254f,glass)
                repeat(6) { k ->
                    val a = k*PI/3
                    face(ice,x,.39f,z,x+.26f*cos(a).toFloat(),.39f+.26f*sin(a).toFloat(),z,
                        x+.26f*cos(a+.37).toFloat(),.39f+.26f*sin(a+.37).toFloat(),z,side=i)
                }
                disc(.078f,white,8)
            }
        }
        face(glass,-2.36f,.42f,-.52f,-2.36f,.42f,.52f,-2.36f,.85f,.57f,-2.36f,.85f,-.57f,end=-1)
        for (k in -6..6) {
            val z = k*.078f
            face(chrome,-2.37f,.45f,z,-2.37f,.45f,z+.018f,-2.37f,.83f,z+.018f,-2.37f,.83f,z,end=-1)
        }
        face(Color(0xffff455a),2.35f,.79f,-.56f,2.35f,.79f,.56f,2.35f,.84f,.56f,2.35f,.84f,-.56f,end=1)
        layer(1.06f,1.64f,-1.36f,2.2f,.88f,-.54f,1.89f,.75f,glass,trim,ice)
        for (i in intArrayOf(-1,1)) {
            for (x in floatArrayOf(-.04f,1.04f,1.74f)) {
                face(rubber,x,1.06f,.88f*i,x+.09f,1.06f,.88f*i,x+.06f,1.64f,.75f*i,x-.03f,1.64f,.75f*i,side=i)
            }
        }
        layer(1.64f,1.71f,-.58f,1.96f,.78f,-.53f,1.91f,.73f,chrome,white,white)
        face(glass,-.4f,1.72f,-.57f,1.48f,1.72f,-.57f,1.48f,1.72f,.57f,-.4f,1.72f,.57f)
    }
}

@Composable
internal fun LowPolySuv(angle: Float, zoom: Boolean, modifier: Modifier) {
    val mesh = remember { SuvMesh() }
    Canvas(modifier) {
        val r = angle * PI.toFloat()/180f
        val s = sin(r)
        val c = cos(r)
        val scale = min(size.width/5.45f,size.height/3.15f) * if (zoom) 1.24f else 1f
        val mid = center
        val half = (abs(s)*1.5f+1f)*scale
        drawOval(Color.Black.copy(alpha=.24f),Offset(mid.x-half,mid.y+scale*.54f),Size(half*2,scale*.62f))
        for (panel in mesh.panels) {
            if (panel.side*s<0f || panel.end*c>0f) continue
            val p = panel.points
            val path = mesh.path
            path.rewind()
            var i = 0
            while (i<p.size) {
                val x = p[i]
                val z = p[i+2]
                val u = mid.x+(x*s+z*c)*scale
                val v = mid.y+((.87f-p[i+1])*.962f+(z*s-x*c)*.271f)*scale
                if (i==0) path.moveTo(u,v) else path.lineTo(u,v)
                i+=3
            }
            path.close()
            drawPath(path,panel.color)
        }
    }
}
