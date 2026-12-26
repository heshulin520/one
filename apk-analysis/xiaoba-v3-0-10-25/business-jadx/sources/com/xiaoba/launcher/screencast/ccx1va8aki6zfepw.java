package com.xiaoba.launcher.screencast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import com.jcraft.jsch.SftpATTRS;
import com.xiaoba.launcher.screencast.minimap.c6tprukysymbf2;
import defpackage.aw;
import defpackage.bv3;
import defpackage.bw;
import defpackage.eu;
import defpackage.gk2;
import defpackage.gq2;
import defpackage.kb3;
import defpackage.kl3;
import defpackage.ls2;
import defpackage.ml3;
import defpackage.ow1;
import defpackage.pw1;
import defpackage.r00;
import defpackage.rd1;
import defpackage.s00;
import defpackage.se2;
import defpackage.sv;
import defpackage.t00;
import defpackage.u00;
import defpackage.uk0;
import defpackage.us3;
import defpackage.v00;
import defpackage.v21;
import defpackage.w00;
import defpackage.xh;
import defpackage.xv;
import defpackage.yu1;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import okhttp3.HttpUrl;

/* JADX INFO: loaded from: D:\codex_file_02\instrument-assistant-workspace\apk-analysis\xiaoba-v3-0-10-25\static-recovery\restored-classes.dex */
public class ccx1va8aki6zfepw extends FrameLayout implements bv3 {
    public LinearGradient f10;
    public boolean f11;
    public final Paint f12;
    public final Path f13;
    public final RectF f14;
    public LinearGradient f15;
    public r00 f16;
    public float f17;
    public LinearGradient f18;
    public RadialGradient f19;
    public LinearGradient f1a;
    public boolean f1b;
    public float f1c;
    public float f1d;
    public float f1e;
    public float f1f;
    public float f1g;
    public float f1h;
    public float f1i;
    public float f1j;
    public float f1k;
    public float f1l;
    public float f1m;
    public float f1n;
    public final kb3 f1o;
    public RadialGradient f1p;
    public long f1q;
    public RadialGradient f1r;
    public long f1s;
    public int f1t;
    public Bitmap f1u;
    public float f1v;
    public Bitmap f1w;
    public SweepGradient f1x;
    public long f1y;
    public int f1z;
    public long f20;
    public final float[] f21;
    public Bitmap f22;
    public u00 f23;
    public aw f24;
    public float f25;
    public float f26;
    public final RectF f27;
    public v00 f28;
    public final Paint f29;
    public float f2a;
    public uk0 f2b;
    public final Paint f2c;
    public s00 f2d;
    public final Paint f2e;
    public Bitmap f2f;
    public u00 f2g;
    public long f2h;
    public final float[] f2i;
    public float f2j;
    public final float[] f2k;
    public boolean f2l;
    public final Paint f2m;
    public float f2n;
    public int f2o;
    public final Matrix f2p;
    public float f2q;
    public LinearGradient f2r;
    public float f2s;
    public long f2t;
    public Bitmap f2u;
    public boolean f2v;
    public final RectF f2w;
    public ls2 f2x;
    public long f2y;
    public final v21 f2z;
    public float f30;
    public float f31;
    public String f32;
    public boolean f33;
    public String f34;
    public s00 f35;
    public long f36;
    public final sv f37;
    public final String[] f38;
    public int f39;
    public float f3a;
    public float fb;
    public long fc;
    public String fd;
    public boolean fe;
    public float ff;
    public float fg;
    public ow1 fh;
    public xh fi;
    public ml3 fj;
    public float fk;
    public final Paint fl;
    public float fm;
    public final RectF fn;
    public bw fo;
    public c6tprukysymbf2 fp;
    public int fq;
    public w00 fr;
    public float fs;
    public float ft;
    public final Paint fu;
    public boolean fv;
    public final Typeface fw;
    public final Typeface fx;
    public SweepGradient fy;
    public int fz;
    public final rd1 lI1I;
    public static final v00 f8 = new v00(322.0f, 1598.0f, 700.0f);
    public static final v00 f9 = new v00(432.0f, 1488.0f, 580.0f);
    public static final v00 fa = new v00(322.0f, 1598.0f, 700.0f, false, true);
    public static final float[] f0 = {0.0f, 0.125f, 0.375f, 0.625f, 0.875f, 1.0f};
    public static final float[] f1 = {0.0f, 0.1333f, 0.4588f, 0.7529f, 0.9843f, 1.0f};
    public static final int[] f2 = {0, 40, 80, 120, 160, yu1.DEFAULT_DRAG_ANIMATION_DURATION, 240};
    public static final int[] f3 = {0, 60, 120, 180, 240};
    public static final PathInterpolator f4 = new PathInterpolator(0.2f, 0.8f, 0.2f, 1.0f);
    public static final t00 f5 = new t00(190.0f, 1730.0f, 100.0f, 540.0f, 60.0f, true, 350.0f, 300.0f, 1570.0f, 300.0f, 104.0f, 185.0f, 252.0f);
    public static final t00 f6 = new t00(300.0f, 1620.0f, 100.0f, 540.0f, 60.0f, true, 460.0f, 300.0f, 1460.0f, 300.0f, 104.0f, Float.NaN, Float.NaN);
    public static final t00 f7 = new t00(622.0f, 1298.0f, 150.0f, 560.0f, 40.0f, false, 740.0f, 215.0f, 1180.0f, 215.0f, 52.0f, 312.0f, 408.0f);

    public ccx1va8aki6zfepw(Context context) {
        this(context, null);
    }

    public ccx1va8aki6zfepw(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
        this.lI1I = new rd1(this);
        this.f12 = new Paint(1);
        Paint paint = new Paint(1);
        this.f2m = paint;
        Paint paint2 = new Paint(129);
        this.fu = paint2;
        this.f2c = new Paint(3);
        Paint paint3 = new Paint(1);
        this.fl = paint3;
        this.f2e = new Paint(2);
        this.fn = new RectF();
        this.f27 = new RectF();
        this.f13 = new Path();
        this.f2p = new Matrix();
        this.fr = w00.DIAL;
        this.f28 = f8;
        this.f2n = 19.0f;
        this.fk = 700.0f;
        this.f24 = aw.COVER;
        this.f2b = uk0.lIlI;
        this.f14 = new RectF();
        this.f29 = new Paint();
        this.fo = bw.FOLLOW_COVER;
        this.f2d = gk2.IOoO(338.0f, 1.0f);
        this.ft = 338.0f;
        this.f26 = 1.0f;
        this.fm = 338.0f;
        this.f25 = 1.0f;
        this.f17 = 338.0f;
        this.f2q = 1.0f;
        this.fs = 338.0f;
        this.f2a = 1.0f;
        this.f1o = new kb3(0.0f);
        this.f1q = -1L;
        this.f20 = -1L;
        this.f2w = new RectF();
        this.f32 = HttpUrl.FRAGMENT_ENCODE_SET;
        this.f34 = HttpUrl.FRAGMENT_ENCODE_SET;
        this.f38 = new String[5];
        this.f39 = SftpATTRS.SSH_FILEXFER_ATTR_EXTENDED;
        this.fi = new xh();
        this.fx = Typeface.DEFAULT;
        this.f1b = true;
        this.f1c = 402.0f;
        this.f1d = 68.0f;
        this.f1e = 44.0f;
        this.f1f = 28.0f;
        this.f1h = 233.0f;
        this.f1j = 571.0f;
        this.f1l = 81.0f;
        this.f1n = Float.NaN;
        this.f1v = Float.NaN;
        this.f21 = new float[4];
        this.f23 = u00.SPEED;
        this.f2g = u00.RPM;
        this.f2i = new float[]{Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN};
        this.f2k = new float[]{Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN};
        this.f2z = new v21(3);
        this.f31 = Float.NaN;
        this.f37 = new sv(1, this);
        setWillNotDraw(false);
        Typeface typefaceCreate = Typeface.create(Typeface.DEFAULT, 1);
        this.fw = typefaceCreate;
        paint2.setTypeface(typefaceCreate);
        paint2.setTextAlign(Paint.Align.CENTER);
        paint2.setLinearText(true);
        paint.setStyle(Paint.Style.STROKE);
        paint3.setStyle(Paint.Style.STROKE);
    }

    public static float lloO(float f, float f10) {
        return Math.max(0.0f, Math.min(f10, f));
    }

    public static int m90(float f, int i) {
        return Color.rgb(kl3.OIlI(255 - Color.red(i), f, Color.red(i)), kl3.OIlI(255 - Color.green(i), f, Color.green(i)), Math.round(((255 - Color.blue(i)) * f) + Color.blue(i)));
    }

    public static v00 mbi(String str, boolean z) {
        if (z) {
            return fa;
        }
        String strReplace = str == null ? HttpUrl.FRAGMENT_ENCODE_SET : str.toUpperCase(Locale.ROOT).replace("-", "_");
        return (strReplace.contains("KX11_A2") || strReplace.contains("KX11A2")) ? f9 : f8;
    }

    public static float mbj(float f, float f10, float f11) {
        float fLloO = lloO((f - f10) / f11, 1.0f);
        return se2.IloI(fLloO, 2.0f, 3.0f, fLloO * fLloO);
    }

    public static float mbk(float f, float f10, float f11) {
        return (f10 * ((float) Math.sin(Math.toRadians(f11)))) + f;
    }

    public static aw mbl(aw awVar, String str, String str2) {
        return (awVar == aw.LYRICS && mbn(str) && mbn(str2)) ? aw.COVER : awVar;
    }

    public static boolean mbm(String str) {
        String strReplace = str == null ? HttpUrl.FRAGMENT_ENCODE_SET : str.toUpperCase(Locale.ROOT).replace("-", "_");
        return strReplace.contains("KX11") || strReplace.contains("CS11_A4");
    }

    public static boolean mbn(String str) {
        return str == null || str.trim().isEmpty();
    }

    public static void mbo(Canvas canvas, float f, float f10, float f11, float f12) {
        canvas.translate(f10, f11);
        canvas.scale(f12, f12);
        canvas.translate(-f, -330.0f);
    }

    public static float mbp(float f) {
        if (f >= 1.0f || f < 0.38f || f > 0.84f) {
            return f >= 1.0f ? -1.0f : 0.0f;
        }
        float f10 = (f - 0.38f) / 0.46f;
        float f11 = f10 < 0.5f ? f10 * 2.0f : (1.0f - f10) * 2.0f;
        return se2.IloI(f11, 2.0f, 3.0f, f11 * f11);
    }

    public static float mbq(float f, float f10, float f11) {
        return f - (f10 * ((float) Math.cos(Math.toRadians(f11))));
    }

    public static int mbr(float f, int i) {
        return (Math.round(lloO(f, 1.0f) * 255.0f) << 24) | (i & 16777215);
    }

    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r1v0 */
    /* JADX WARN: Type inference failed for: r1v1, types: [boolean, int] */
    /* JADX WARN: Type inference failed for: r1v2, types: [boolean, int] */
    /* JADX WARN: Type inference failed for: r1v7 */
    /* JADX WARN: Type inference failed for: r1v8 */
    private static /* synthetic */ boolean xj$cff() {
        char c = 2;
        int i = 0;
        while (c != 0) {
            if (c == 1) {
                i ^= 2;
                c = 0;
            } else if (c == 2) {
                i++;
                c = 4;
            } else if (c == 3) {
                i ^= 5;
                c = 5;
            } else if (c == 4) {
                i ^= 6;
                c = 3;
            } else {
                if (c != 5) {
                    return i;
                }
                i ^= 6;
                c = 1;
            }
        }
        return i - 5;
    }

    private static /* synthetic */ boolean xj$opaq() {
        return 0 == 0;
    }

    public final void I0lO(Canvas canvas, float f, float f10, float f11) {
        if (f11 <= 0.0f) {
            return;
        }
        if (this.f1r == null || this.f1t != this.f2d.IlOl || this.f1v != f) {
            this.f1t = this.f2d.IlOl;
            this.f1v = f;
            this.f1r = new RadialGradient(960.0f, f, f10, mbr(0.38f, this.f2d.IlOl), mbr(0.0f, this.f2d.IlOl), Shader.TileMode.CLAMP);
        }
        Paint paint = this.f12;
        paint.setShader(this.f1r);
        paint.setAlpha(Math.round(f11 * 255.0f));
        canvas.drawCircle(960.0f, f, f10, paint);
        paint.setShader(null);
        paint.setAlpha(255);
    }

    public final void IIOl(Canvas canvas, float f) {
        if (this.f10 == null) {
            int[] iArr = {-16777216, -16777216, -436207616, -1644167168, 1291845632, 335544320, 0};
            float[] fArr = {0.0f, 0.5f, 0.62f, 0.74f, 0.86f, 0.95f, 1.0f};
            this.f10 = new LinearGradient(0.0f, 0.0f, 700.0f, 0.0f, iArr, fArr, Shader.TileMode.CLAMP);
            this.f18 = new LinearGradient(1920.0f, 0.0f, 1220.0f, 0.0f, iArr, fArr, Shader.TileMode.CLAMP);
            this.f19 = new RadialGradient(960.0f, 360.0f, 1150.0f, new int[]{0, 0, -1946157056}, new float[]{0.0f, 0.45f, 1.0f}, Shader.TileMode.CLAMP);
            this.f1a = new LinearGradient(0.0f, 590.0f, 0.0f, 720.0f, new int[]{0, -352321536, -352321536}, new float[]{0.0f, 0.7f, 1.0f}, Shader.TileMode.CLAMP);
        }
        Paint paint = this.f12;
        paint.setColor(-16777216);
        paint.setAlpha(Math.round(255.0f * f));
        if (this.fr == w00.RING) {
            paint.setShader(this.f19);
            canvas.drawRect(0.0f, 0.0f, 1920.0f, 720.0f, paint);
        } else {
            Matrix matrix = this.f2p;
            this.f28.getClass();
            matrix.setScale(1.0f, 1.0f, 322.0f, 0.0f);
            matrix.postTranslate(this.f28.IllI - 322.0f, 0.0f);
            this.f10.setLocalMatrix(matrix);
            paint.setShader(this.f10);
            canvas.drawRect(0.0f, 0.0f, this.f28.IllI + 378.0f, 720.0f, paint);
            this.f28.getClass();
            matrix.setScale(1.0f, 1.0f, 1598.0f, 0.0f);
            matrix.postTranslate(this.f28.lIlI - 1598.0f, 0.0f);
            this.f18.setLocalMatrix(matrix);
            paint.setShader(this.f18);
            canvas.drawRect(this.f28.lIlI - 378.0f, 0.0f, 1920.0f, 720.0f, paint);
        }
        paint.setShader(this.f1a);
        canvas.drawRect(0.0f, 590.0f, 1920.0f, 720.0f, paint);
        paint.setShader(null);
        paint.setAlpha(255);
    }

    public final void IIlO(Canvas canvas, boolean z, float f, float f10, float f11, Paint paint) {
        if (f10 <= f) {
            return;
        }
        float[] fArr = this.f21;
        float f12 = fArr[0] + f11;
        RectF rectF = this.fn;
        float f13 = fArr[1];
        float f14 = fArr[2];
        rectF.set(f13 - f12, f14 - f12, f13 + f12, f14 + f12);
        float fLOlI = lOlI(f, z);
        canvas.drawArc(rectF, fLOlI, lOlI(f10, z) - fLOlI, false, paint);
    }

    public final void IOIO(Canvas canvas, String str, float f, float f10, float f11, long j, boolean z) {
        if (mbn(str)) {
            return;
        }
        Paint paint = this.fu;
        paint.setTextAlign(Paint.Align.LEFT);
        float fMeasureText = paint.measureText(str);
        if (fMeasureText <= f10) {
            if (z) {
                f += (f10 - fMeasureText) / 2.0f;
            }
            canvas.drawText(str, f, f11, paint);
        } else {
            float f12 = fMeasureText - f10;
            long jRound = Math.round(((f12 / 40.0f) + 4.0f) * 1000.0f);
            float fLloO = lloO((((Math.max(0L, j) % jRound) / jRound) - 0.18f) / 0.64f, 1.0f);
            float textSize = paint.getTextSize();
            canvas.save();
            canvas.clipRect(f, f11 - (1.3f * textSize), f10 + f, (textSize * 0.5f) + f11);
            canvas.drawText(str, f - (f12 * fLloO), f11, paint);
            canvas.restore();
            this.fv = true;
        }
        paint.setTextAlign(Paint.Align.CENTER);
    }

    public final void IOOl() {
        boolean z = getVisibility() == 0 && (!isAttachedToWindow() || (isShown() && getWindowVisibility() == 0));
        if (!lIll() || !z) {
            c6tprukysymbf2 c6tprukysymbf2Var = this.fp;
            if (c6tprukysymbf2Var != null) {
                removeView(c6tprukysymbf2Var);
                this.fp = null;
                return;
            }
            return;
        }
        if (this.fp != null) {
            return;
        }
        c6tprukysymbf2 c6tprukysymbf2Var2 = new c6tprukysymbf2(getContext());
        this.fp = c6tprukysymbf2Var2;
        c6tprukysymbf2Var2.setPreviewMode(this.f2l);
        this.f2b.IllI(this.fp);
        this.fp.setPivotX(0.0f);
        this.fp.setPivotY(0.0f);
        addView(this.fp);
    }

    public final void IOlI(Canvas canvas, float f, float f10, float f11) {
        Bitmap bitmap = this.f1u;
        if (bitmap == null || bitmap.isRecycled() || f11 <= 0.0f) {
            return;
        }
        RectF rectF = this.f27;
        float f12 = f10 / 2.0f;
        rectF.set(960.0f - f12, f, f12 + 960.0f, f10 + f);
        canvas.save();
        Path path = this.f13;
        path.rewind();
        path.addRoundRect(rectF, 12.0f, 12.0f, Path.Direction.CW);
        canvas.clipPath(path);
        Paint paint = this.f2c;
        se2.OlIl(f11, 255.0f, paint);
        canvas.drawBitmap(this.f1u, (Rect) null, rectF, paint);
        canvas.restore();
    }

    public final float IOoO(float f, float f10, boolean z) {
        float[] fArr = this.f21;
        return ((fArr[0] + f10) * ((float) Math.cos(Math.toRadians(lOlI(f, z))))) + fArr[1];
    }

    public final void Il1l(Canvas canvas, long j, float f) {
        float f10;
        if (f <= 0.0f) {
            return;
        }
        OloI(402.0f, 68.0f, 44.0f, 28.0f, 233.0f, 571.0f, this.f28.IlOl);
        this.f1l = 81.0f;
        Bitmap bitmap = this.f1u;
        float f11 = (bitmap == null || bitmap.isRecycled()) ? 0.0f : 88.0f;
        Paint paint = this.fu;
        paint.setTextSize(34.0f);
        float fMeasureText = paint.measureText(this.f32);
        Typeface typeface = this.fx;
        paint.setTypeface(typeface);
        paint.setTextSize(26.0f);
        float fMeasureText2 = paint.measureText(this.f34);
        Typeface typeface2 = this.fw;
        paint.setTypeface(typeface2);
        float fMin = Math.min((this.fk - f11) - 20.0f, Math.max(fMeasureText, fMeasureText2));
        float f12 = 960.0f - ((((f11 > 0.0f ? 20.0f : 0.0f) + f11) + fMin) / 2.0f);
        if (f11 > 0.0f) {
            RectF rectF = this.f27;
            rectF.set(f12, 134.0f, f12 + f11, f11 + 134.0f);
            canvas.save();
            Path path = this.f13;
            path.rewind();
            path.addRoundRect(rectF, 12.0f, 12.0f, Path.Direction.CW);
            canvas.clipPath(path);
            Paint paint2 = this.f2c;
            se2.OlIl(f, 255.0f, paint2);
            canvas.drawBitmap(this.f1u, (Rect) null, rectF, paint2);
            canvas.restore();
            f10 = f11 + 20.0f + f12;
        } else {
            f10 = f12;
        }
        long j2 = j - this.f36;
        paint.setColor(-1);
        paint.setAlpha(Math.round(f * 255.0f));
        paint.setTextSize(34.0f);
        float f13 = f10;
        IOIO(canvas, this.f32, f13, fMin, 170.0f, j2, false);
        paint.setTypeface(typeface);
        paint.setTextSize(26.0f);
        paint.setAlpha(Math.round(191.0f * f));
        IOIO(canvas, this.f34, f13, fMin, 210.0f, j2, false);
        paint.setTypeface(typeface2);
        l0Ol(canvas, j, f);
    }

    public final void IlII() {
        bw bwVar = this.fo;
        if (bwVar == bw.FOLLOW_COVER) {
            this.fm = this.f17;
            this.f25 = this.f1u == null ? this.f25 : this.f2q;
        } else {
            this.fm = bwVar.o1Ol;
            this.f25 = bwVar.IloI;
        }
        OIl1();
    }

    public final boolean IlOO() {
        w00 w00Var;
        return this.f28.IIlO || (w00Var = this.fr) == w00.CORE || w00Var == w00.CORNER || w00Var == w00.EMBRACE;
    }

    public final void IllI(Bitmap bitmap) {
        Bitmap bitmapCreateBitmap;
        this.f1w = this.f1u;
        this.f1y = SystemClock.uptimeMillis();
        this.f1u = bitmap;
        if (bitmap == null || bitmap.isRecycled()) {
            bitmapCreateBitmap = null;
        } else {
            try {
                int[] iArr = new int[4096];
                Bitmap.createScaledBitmap(bitmap, 64, 64, true).getPixels(iArr, 0, 64, 0, 0, 64, 64);
                float[] fArrO0oO = gk2.o0oO(iArr);
                this.f17 = fArrO0oO[0];
                this.f2q = fArrO0oO[1];
                int[] iArr2 = new int[Math.max(64, 64)];
                for (int i = 0; i < 3; i++) {
                    for (int i2 = 0; i2 < 64; i2++) {
                        gk2.IlOl(i2 * 64, 1, iArr, iArr2);
                    }
                    for (int i3 = 0; i3 < 64; i3++) {
                        gk2.IlOl(i3, 64, iArr, iArr2);
                    }
                }
                for (int i4 = 0; i4 < 4096; i4++) {
                    int i5 = iArr[i4];
                    float f = (i5 >> 16) & 255;
                    float f10 = (i5 >> 8) & 255;
                    float f11 = i5 & 255;
                    float f12 = (0.114f * f11) + (0.587f * f10) + (0.299f * f);
                    iArr[i4] = gk2.IIlO((((f11 - f12) * 1.25f) + f12) / 255.0f) | ((-16777216) & i5) | (gk2.IIlO((((f - f12) * 1.25f) + f12) / 255.0f) << 16) | (gk2.IIlO((((f10 - f12) * 1.25f) + f12) / 255.0f) << 8);
                }
                bitmapCreateBitmap = Bitmap.createBitmap(iArr, 64, 64, Bitmap.Config.ARGB_8888);
                float fMax = 0.0f;
                for (int i6 = 18; i6 < 46; i6++) {
                    float f13 = 0.0f;
                    for (int i7 = 20; i7 < 44; i7++) {
                        int i8 = iArr[(i6 * 64) + i7];
                        f13 += ((i8 & 255) * 0.114f) + (((i8 >> 8) & 255) * 0.587f) + (((i8 >> 16) & 255) * 0.299f);
                    }
                    fMax = Math.max(fMax, f13 / Math.max(1, 24));
                }
                this.f2j = fMax;
            } catch (OutOfMemoryError | RuntimeException unused) {
                bitmapCreateBitmap = null;
            }
        }
        if (bitmapCreateBitmap == null) {
            this.f2j = 0.0f;
        }
        this.f2f = this.f22;
        this.f22 = bitmapCreateBitmap;
        this.f2h = SystemClock.uptimeMillis();
        IlII();
    }

    public final void IloI(Canvas canvas, float f, float f10, float f11, float f12) {
        float fMbk = mbk(f, f10, f11);
        float fMbq = mbq(330.0f, f10, f11);
        float fMin = Math.min(1.0f, f12 * 4.0f);
        Paint paint = this.f12;
        paint.setShader(null);
        paint.setColor(this.f2d.IlOl);
        paint.setAlpha(Math.round(60.0f * fMin));
        canvas.drawCircle(fMbk, fMbq, 18.0f, paint);
        paint.setAlpha(Math.round(120.0f * fMin));
        canvas.drawCircle(fMbk, fMbq, 10.0f, paint);
        paint.setColor(-1);
        paint.setAlpha(Math.round(fMin * 255.0f));
        canvas.drawCircle(fMbk, fMbq, 5.0f, paint);
        paint.setAlpha(255);
    }

    public final void IloO(float f, float f10, Canvas canvas, String str) {
        Paint paint = this.fu;
        canvas.drawText(str, f, f10 - ((paint.descent() + paint.ascent()) / 2.0f), paint);
    }

    public final void O0O0() {
        this.f1q = SystemClock.uptimeMillis();
        this.f1i = 0.0f;
        this.f1m = 0.0f;
        kb3 kb3Var = this.f1o;
        kb3Var.lIlI(0.0f);
        kb3Var.setTarget(this.f1k);
        OIl1();
    }

    public final void O1lO(Canvas canvas, long j, float f) {
        if (this.f2u == null) {
            lI1I(canvas, j, f);
            return;
        }
        float fMbj = mbj((j - this.f2y) / 280.0f, 0.0f, 1.0f);
        Paint paint = this.f2c;
        paint.setAlpha(Math.round((1.0f - fMbj) * 255.0f));
        Bitmap bitmap = this.f2u;
        RectF rectF = this.f2w;
        canvas.drawBitmap(bitmap, (Rect) null, rectF, paint);
        paint.setAlpha(255);
        if (fMbj > 0.0f) {
            int iSaveLayerAlpha = canvas.saveLayerAlpha(rectF.left, rectF.top, rectF.right, rectF.bottom, Math.round(fMbj * 255.0f));
            lI1I(canvas, j, f);
            canvas.restoreToCount(iSaveLayerAlpha);
        }
    }

    public final void OIOl(float f, float f10, Canvas canvas, boolean z, boolean z2) {
        int i;
        int i2;
        if (f10 <= 0.0f) {
            return;
        }
        int i3 = z ? 32 : 52;
        int i4 = z ? 8 : 13;
        float f11 = z ? 0.8125f : 2.0f;
        Paint paint = this.f2m;
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeWidth(1.6f);
        int i5 = 0;
        for (int i6 = 0; i6 <= i3; i6++) {
            float f12 = i6 / i3;
            if (f12 > f10) {
                break;
            }
            if (z2) {
                i2 = -16777216;
            } else if (f12 >= f11) {
                Objects.requireNonNull(this.f2d);
                i2 = -45730;
            } else {
                i2 = this.f2d.lOlI;
            }
            paint.setColor(i2);
            lIOO(canvas, f, 330.0f, (f12 * 270.0f) - 135.0f, 206.0f, 212.0f);
        }
        paint.setStrokeWidth(2.2f);
        int i7 = 0;
        while (true) {
            int i8 = -1;
            if (i7 > i4) {
                break;
            }
            float f13 = i7 / i4;
            if (f13 > f10) {
                break;
            }
            if (z2) {
                i8 = -16777216;
            } else if (f13 > f11) {
                Objects.requireNonNull(this.f2d);
                i8 = -45730;
            }
            paint.setColor(i8);
            lIOO(canvas, f, 330.0f, (f13 * 270.0f) - 135.0f, 201.0f, 212.0f);
            i7++;
        }
        Paint paint2 = this.fu;
        paint2.setTextSize(this.f2n);
        paint2.setAlpha(255);
        if (!z) {
            int[] iArr = f2;
            while (i5 < 7) {
                int i9 = iArr[i5];
                float f14 = i9 / 260.0f;
                if (f14 > f10) {
                    return;
                }
                paint2.setColor(z2 ? -16777216 : -1);
                oIOl(canvas, String.valueOf(i9), f, 330.0f, 187.0f, (f14 * 270.0f) - 135.0f);
                i5++;
            }
            return;
        }
        while (i5 <= 8) {
            float f15 = i5 / 8.0f;
            if (f15 > f10) {
                return;
            }
            if (z2) {
                i = -16777216;
            } else if (i5 * 1000 >= 7000.0f) {
                Objects.requireNonNull(this.f2d);
                i = -45730;
            } else {
                i = -1;
            }
            paint2.setColor(i);
            oIOl(canvas, String.valueOf(i5), f, 330.0f, 187.0f, (f15 * 270.0f) - 135.0f);
            i5++;
        }
    }

    public final void OIl1() {
        if (getVisibility() == 0) {
            this.lI1I.IlOl(30);
        }
    }

    /* JADX WARN: Failed to calculate best type for var: r3v18 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v18 ??, new type: int
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.calculateFromBounds(FixTypesVisitor.java:159)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.setBestType(FixTypesVisitor.java:136)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:241)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /* JADX WARN: Failed to calculate best type for var: r3v18 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v18 ??, new type: int
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r3v19 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v19 ??, new type: int
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r3v20 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v20 ??, new type: int
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r5v5 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r5v5 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.calculateFromBounds(FixTypesVisitor.java:159)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.setBestType(FixTypesVisitor.java:136)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:241)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /* JADX WARN: Failed to calculate best type for var: r5v5 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r5v5 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r5v9 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r5v9 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r7v6 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r7v6 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.calculateFromBounds(FixTypesVisitor.java:159)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.setBestType(FixTypesVisitor.java:136)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:241)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /* JADX WARN: Failed to calculate best type for var: r7v6 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r7v6 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r7v9 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r7v9 ??, new type: android.graphics.Paint
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /*  JADX ERROR: Types fix failed
        jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v18 ??, new type: byte
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryPossibleTypes(FixTypesVisitor.java:186)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:245)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
        Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
        	... 5 more
        */
    public final void OIlI(android.graphics.Canvas r29, defpackage.t00 r30, boolean r31, defpackage.u00 r32, float r33, float r34) {
        /*
            Method dump skipped, instruction units count: 671
            To view this dump add '--comments-level debug' option
        */
        throw new UnsupportedOperationException("Method not decompiled: com.xiaoba.launcher.screencast.ccx1va8aki6zfepw.OIlI(android.graphics.Canvas, t00, boolean, u00, float, float):void");
    }

    public final void OOll(Canvas canvas, long j, float f, float f10) {
        int i;
        Rect rect;
        float f11;
        float f12 = 0.0f;
        if (f <= 0.0f) {
            return;
        }
        Bitmap bitmap = this.f1u;
        Bitmap bitmap2 = (bitmap == null || bitmap.isRecycled()) ? null : this.f1u;
        float fLloO = lloO((j - this.f1y) / 500.0f, 1.0f);
        Bitmap bitmap3 = this.f1w;
        Bitmap bitmap4 = (bitmap3 == null || bitmap3.isRecycled() || fLloO >= 1.0f) ? null : this.f1w;
        float f13 = 26.0f;
        if (bitmap2 == null && bitmap4 == null) {
            i = 255;
        } else {
            float fSin = (((((float) Math.sin(((double) f) * 3.141592653589793d)) * 0.045f) + ((0.16f * f) + 0.84f)) * 320.0f) / 2.0f;
            RectF rectF = this.f27;
            rectF.set(960.0f - fSin, 330.0f - fSin, 960.0f + fSin, fSin + 330.0f);
            Paint paint = this.f12;
            paint.setShader(null);
            int i2 = 4;
            while (i2 >= 1) {
                paint.setColor(-16777216);
                paint.setAlpha(Math.round(f * f13));
                float f14 = i2;
                float f15 = 5.0f * f14;
                float f16 = (f14 * 6.0f) + 14.0f;
                canvas.drawRoundRect(rectF.left - f15, 16.0f + (rectF.top - (3.0f * f14)), rectF.right + f15, rectF.bottom + f15 + 14.0f, f16, f16, paint);
                i2--;
                f13 = 26.0f;
            }
            i = 255;
            paint.setAlpha(255);
            canvas.save();
            Path path = this.f13;
            path.rewind();
            path.addRoundRect(rectF, 14.0f, 14.0f, Path.Direction.CW);
            canvas.clipPath(path);
            Paint paint2 = this.f2c;
            if (bitmap4 != null) {
                f11 = 1.0f;
                se2.OlIl(f * 255.0f, bitmap2 == null ? 1.0f - fLloO : 1.0f, paint2);
                rect = null;
                canvas.drawBitmap(bitmap4, (Rect) null, rectF, paint2);
            } else {
                rect = null;
                f11 = 1.0f;
            }
            if (bitmap2 != null) {
                float f17 = 255.0f * f;
                if (bitmap4 == null) {
                    fLloO = f11;
                }
                se2.OlIl(f17, fLloO, paint2);
                canvas.drawBitmap(bitmap2, rect, rectF, paint2);
            }
            canvas.restore();
            f12 = 0.0f;
        }
        int i3 = i;
        if (f10 <= f12) {
            return;
        }
        long j2 = j - this.f36;
        Paint paint3 = this.fu;
        paint3.setColor(-1);
        paint3.setTextSize(30.0f);
        paint3.setAlpha(Math.round(f10 * 255.0f));
        IOIO(canvas, this.f32, 720.0f, 480.0f, 541.0f, j2, true);
        paint3.setTypeface(this.fx);
        paint3.setTextSize(26.0f);
        paint3.setAlpha(Math.round(199.0f * f10));
        IOIO(canvas, this.f34, 720.0f, 480.0f, 575.0f, j2, true);
        paint3.setTypeface(this.fw);
        paint3.setAlpha(i3);
    }

    public final void OlIl(Canvas canvas, float f, float f10, float f11, float f12, float f13, long j, float f14) {
        if (f14 <= 0.0f) {
            return;
        }
        Paint paint = this.fu;
        paint.setColor(-1);
        paint.setTextSize(f12);
        paint.setAlpha(Math.round(255.0f * f14));
        float f15 = 960.0f - (f / 2.0f);
        IOIO(canvas, this.f32, f15, f, f10, j, true);
        paint.setTypeface(this.fx);
        paint.setTextSize(f13);
        paint.setAlpha(Math.round(184.0f * f14));
        IOIO(canvas, this.f34, f15, f, f11, j, true);
        paint.setTypeface(this.fw);
        paint.setAlpha(255);
    }

    public final void OllO(Canvas canvas, float f, boolean z, float f10, float f11, float f12, float f13) {
        float fLloO = lloO(f10, 1.0f);
        if (this.fr == w00.RING) {
            lOIl(canvas, f, z, fLloO, f11, f12, f13);
        } else {
            lIOl(canvas, f, z, fLloO, f11, f12, f13);
        }
    }

    public final void OloI(float f, float f10, float f11, float f12, float f13, float f14, float f15) {
        this.f1c = f;
        this.f1d = f10;
        this.f1e = f11;
        this.f1f = f12;
        this.f1h = f13;
        this.f1j = f14;
        this.f1l = (f14 - f13) * 0.24f;
        this.fk = f15;
    }

    @Override // android.view.ViewGroup
    public final boolean drawChild(Canvas canvas, View view, long j) {
        LinearGradient linearGradient;
        boolean zDrawChild = super.drawChild(canvas, view, j);
        if (view == this.fp && (linearGradient = this.f15) != null) {
            Paint paint = this.f29;
            paint.setShader(linearGradient);
            RectF rectF = this.f14;
            canvas.drawRect(rectF, paint);
            paint.setShader(this.f2r);
            canvas.drawRect(rectF, paint);
        }
        return zDrawChild;
    }

    public w00 getStyle() {
        return this.fr;
    }

    /* JADX WARN: Code duplicated, block: B:35:0x0129  */
    /* JADX WARN: Code duplicated, block: B:38:0x015b  */
    /* JADX WARN: Code duplicated, block: B:39:0x017d  */
    /* JADX WARN: Code duplicated, block: B:41:0x0189  */
    /* JADX WARN: Code duplicated, block: B:42:0x018d  */
    public final void l0Ol(Canvas canvas, long j, float f) {
        float f10;
        char c;
        float f11;
        int i;
        float fLloO;
        boolean z;
        us3 us3VarIllI;
        float f12;
        float fDescent;
        float f13;
        float f14;
        Canvas canvas2 = canvas;
        float f15 = 1.0f;
        float interpolation = 1.0f - f4.getInterpolation(lloO((j - this.fc) / 600.0f, 1.0f));
        canvas.save();
        float f16 = this.fk / 2.0f;
        char c2 = 0;
        canvas2.clipRect(960.0f - f16, this.f1h, f16 + 960.0f, this.f1j);
        float f17 = 0.0f;
        if (interpolation > 0.0f && !mbn(this.fd)) {
            o1Ol(canvas, this.fd, interpolation - 3.0f, f, 0.0f, 0.0f);
        }
        ccx1va8aki6zfepw ccx1va8aki6zfepwVar = this;
        int i2 = 0;
        while (true) {
            String[] strArr = ccx1va8aki6zfepwVar.f38;
            int length = strArr.length;
            Paint paint = ccx1va8aki6zfepwVar.fu;
            if (i2 >= length) {
                canvas.restore();
                paint.setAlpha(255);
                return;
            }
            String str = strArr[i2];
            if (mbn(str)) {
                i2 = i2;
                f10 = f17;
                c = c2;
                f11 = f15;
                z = false;
            } else {
                float f18 = (i2 - 2) + interpolation;
                if (i2 == 2) {
                    float f19 = (ccx1va8aki6zfepwVar.f1d * f18) + ccx1va8aki6zfepwVar.f1c;
                    float fLloO2 = lloO((ccx1va8aki6zfepwVar.f1j - f19) / ccx1va8aki6zfepwVar.f1l, f15) * lloO((f19 - ccx1va8aki6zfepwVar.f1h) / ccx1va8aki6zfepwVar.f1l, f15);
                    float f20 = ccx1va8aki6zfepwVar.f1f;
                    float fMax = (Math.max(f17, f15 - Math.abs(f18)) * (ccx1va8aki6zfepwVar.f1e - f20)) + f20;
                    float f21 = ccx1va8aki6zfepwVar.f1e;
                    float f22 = fMax / f21;
                    paint.setTextSize(f21);
                    float fMeasureText = paint.measureText(str);
                    float f23 = ccx1va8aki6zfepwVar.fk / f22;
                    ow1 ow1Var = ccx1va8aki6zfepwVar.fh;
                    gq2 gq2VarIlOl = ow1Var != null ? ow1Var.IlOl(ccx1va8aki6zfepwVar.f39, str) : null;
                    long jIIlO = gq2VarIlOl != null ? ccx1va8aki6zfepwVar.fh.IIlO(SystemClock.elapsedRealtime()) : 0L;
                    if (gq2VarIlOl == null) {
                        fLloO = ccx1va8aki6zfepwVar.fb;
                    } else {
                        long j2 = gq2VarIlOl.IlOl;
                        long j3 = gq2VarIlOl.lIlI;
                        if (j2 <= j3) {
                            f19 = f19;
                            i2 = i2;
                            fLloO = 1.0f;
                        } else {
                            fLloO = lloO((jIIlO - j3) / (j2 - j3), 1.0f);
                        }
                        z = false;
                        us3VarIllI = this.fi.IllI(str, gq2VarIlOl, jIIlO, new pw1(paint, 0), fMeasureText, f23, j, 0.036f / f22);
                        if (us3VarIllI.IlOl || (gq2VarIlOl != null && jIIlO < gq2VarIlOl.IlOl)) {
                            this.fv = true;
                        }
                        this.ff = us3VarIllI.lIlI * f22;
                        f12 = 960.0f - (f23 / 2.0f);
                        fDescent = f19 - ((paint.descent() + paint.ascent()) / 2.0f);
                        paint.setColor(-1);
                        canvas.save();
                        f13 = f19;
                        canvas.scale(f22, f22, 960.0f, f13);
                        if (Float.isNaN(us3VarIllI.IllI)) {
                            c = 0;
                            f10 = 0.0f;
                            f11 = 1.0f;
                            if (fMeasureText > f23) {
                                f14 = f12 - us3VarIllI.lIlI;
                            } else {
                                f14 = 960.0f - (fMeasureText / 2.0f);
                            }
                            paint.setTextAlign(Paint.Align.LEFT);
                            paint.setAlpha(Math.round(128.0f * f * fLloO2));
                            canvas.drawText(str, f14, fDescent, paint);
                            canvas.save();
                            float f24 = this.f1d / f22;
                            canvas.clipRect(f14, f13 - f24, (fMeasureText * fLloO) + f14, f24 + f13);
                            paint.setAlpha(Math.round(f * 255.0f * fLloO2));
                            canvas.drawText(str, f14, fDescent, paint);
                            canvas.restore();
                            paint.setTextAlign(Paint.Align.CENTER);
                            canvas.restore();
                        } else {
                            paint.setAlpha(Math.round(f * 255.0f * fLloO2));
                            f10 = 0.0f;
                            c = 0;
                            f11 = 1.0f;
                            eu.OllO(canvas, str, f12, f23 + f12, fDescent, paint, Paint.Align.CENTER, us3VarIllI);
                            canvas.restore();
                        }
                        ccx1va8aki6zfepwVar = this;
                    }
                    z = false;
                    us3VarIllI = this.fi.IllI(str, gq2VarIlOl, jIIlO, new pw1(paint, 0), fMeasureText, f23, j, 0.036f / f22);
                    if (us3VarIllI.IlOl) {
                        this.fv = true;
                    } else {
                        this.fv = true;
                    }
                    this.ff = us3VarIllI.lIlI * f22;
                    f12 = 960.0f - (f23 / 2.0f);
                    fDescent = f19 - ((paint.descent() + paint.ascent()) / 2.0f);
                    paint.setColor(-1);
                    canvas.save();
                    f13 = f19;
                    canvas.scale(f22, f22, 960.0f, f13);
                    if (Float.isNaN(us3VarIllI.IllI)) {
                        paint.setAlpha(Math.round(f * 255.0f * fLloO2));
                        f10 = 0.0f;
                        c = 0;
                        f11 = 1.0f;
                        eu.OllO(canvas, str, f12, f23 + f12, fDescent, paint, Paint.Align.CENTER, us3VarIllI);
                        canvas.restore();
                    } else {
                        c = 0;
                        f10 = 0.0f;
                        f11 = 1.0f;
                        if (fMeasureText > f23) {
                            f14 = f12 - us3VarIllI.lIlI;
                        } else {
                            f14 = 960.0f - (fMeasureText / 2.0f);
                        }
                        paint.setTextAlign(Paint.Align.LEFT);
                        paint.setAlpha(Math.round(128.0f * f * fLloO2));
                        canvas.drawText(str, f14, fDescent, paint);
                        canvas.save();
                        float f25 = this.f1d / f22;
                        canvas.clipRect(f14, f13 - f25, (fMeasureText * fLloO) + f14, f25 + f13);
                        paint.setAlpha(Math.round(f * 255.0f * fLloO2));
                        canvas.drawText(str, f14, fDescent, paint);
                        canvas.restore();
                        paint.setTextAlign(Paint.Align.CENTER);
                        canvas.restore();
                    }
                    ccx1va8aki6zfepwVar = this;
                } else {
                    int i3 = i2;
                    f10 = f17;
                    c = c2;
                    f11 = f15;
                    if (i3 == 1 && ccx1va8aki6zfepwVar.fe) {
                        i = i3;
                        o1Ol(canvas, str, f18, f, interpolation, ccx1va8aki6zfepwVar.fg);
                    } else {
                        i = i3;
                        o1Ol(canvas, str, f18, f, 0.0f, 0.0f);
                    }
                }
                i2 = i + 1;
                canvas2 = canvas;
                f17 = f10;
                c2 = c;
                f15 = f11;
            }
            i = i2;
            i2 = i + 1;
            canvas2 = canvas;
            f17 = f10;
            c2 = c;
            f15 = f11;
        }
    }

    public final void lI1I(Canvas canvas, long j, float f) {
        aw awVarOIol = oIol();
        if (awVarOIol == aw.MAP) {
            return;
        }
        float fMbj = mbj(f, IlOO() ? 0.35f : 0.3f, 0.3f);
        w00 w00Var = this.fr;
        w00 w00Var2 = w00.EMBRACE;
        aw awVar = aw.LYRICS;
        aw awVar2 = aw.COVER;
        if (w00Var == w00Var2) {
            long j2 = j - this.f36;
            if (!this.f28.IIlO) {
                if (awVarOIol == awVar2) {
                    OOll(canvas, j, fMbj, mbj(f, 0.45f, 0.25f));
                    return;
                } else {
                    if (awVarOIol == awVar) {
                        Il1l(canvas, j, fMbj);
                        return;
                    }
                    return;
                }
            }
            if (awVarOIol == awVar2) {
                I0lO(canvas, 330.0f, 260.0f, fMbj);
                canvas.save();
                mbo(canvas, 960.0f, 960.0f, 330.0f, 0.625f);
                OOll(canvas, j, fMbj, 0.0f);
                canvas.restore();
                OlIl(canvas, 340.0f, 462.0f, 494.0f, 28.0f, 22.0f, j2, fMbj);
                return;
            }
            if (awVarOIol == awVar) {
                IOlI(canvas, 150.0f, 80.0f, fMbj);
                OlIl(canvas, 300.0f, 262.0f, 291.0f, 24.0f, 19.0f, j2, fMbj);
                OloI(450.0f, 54.0f, 36.0f, 24.0f, 345.0f, 578.0f, 520.0f);
                l0Ol(canvas, j, fMbj);
                return;
            }
            return;
        }
        w00 w00Var3 = w00.CORE;
        String[] strArr = this.f38;
        if (w00Var == w00Var3) {
            if (mbn(strArr[2]) && mbn(strArr[3])) {
                return;
            }
            v00 v00Var = this.f28;
            float f10 = v00Var == f8 ? 40.0f : 0.0f;
            if (v00Var.IIlO) {
                OloI(520.0f, 46.0f, 34.0f, 26.0f, 492.0f, 584.0f, 620.0f);
            } else {
                OloI(f10 + 535.0f, 52.0f, 38.0f, 30.0f, f10 + 500.0f, f10 + 622.0f, 900.0f);
            }
            l0Ol(canvas, j, fMbj);
            return;
        }
        if (w00Var != w00.CORNER) {
            if (!this.f28.IIlO) {
                canvas.save();
                this.f28.getClass();
                this.f28.getClass();
                mbo(canvas, 960.0f, 960.0f, 330.0f, 1.0f);
                if (awVarOIol == awVar2) {
                    OOll(canvas, j, fMbj, mbj(f, 0.45f, 0.25f));
                } else {
                    Il1l(canvas, j, fMbj);
                }
                canvas.restore();
                return;
            }
            long j3 = j - this.f36;
            if (awVarOIol == awVar2) {
                I0lO(canvas, 320.0f, 240.0f, fMbj);
                canvas.save();
                mbo(canvas, 960.0f, 960.0f, 320.0f, 0.59375f);
                OOll(canvas, j, fMbj, 0.0f);
                canvas.restore();
                OlIl(canvas, 280.0f, 462.0f, 494.0f, 28.0f, 22.0f, j3, fMbj);
                return;
            }
            if (awVarOIol == awVar) {
                IOlI(canvas, 172.0f, 64.0f, fMbj);
                OlIl(canvas, 210.0f, 266.0f, 294.0f, 22.0f, 18.0f, j3, fMbj);
                OloI(520.0f, 48.0f, 34.0f, 24.0f, 474.0f, 584.0f, 600.0f);
                l0Ol(canvas, j, fMbj);
                return;
            }
            return;
        }
        boolean z = this.f28.IIlO;
        float f11 = z ? 295.0f : 250.0f;
        long j4 = j - this.f36;
        if (z) {
            I0lO(canvas, 255.0f, 200.0f, fMbj);
            Bitmap bitmap = this.f1u;
            if (bitmap != null && !bitmap.isRecycled()) {
                canvas.save();
                mbo(canvas, 960.0f, 960.0f, 255.0f, 0.46875f);
                OOll(canvas, j, fMbj, 0.0f);
                canvas.restore();
            }
            OlIl(canvas, 220.0f, 356.0f, 382.0f, 24.0f, 19.0f, j4, fMbj);
            if (mbn(strArr[2]) && mbn(strArr[3])) {
                return;
            }
            OloI(508.0f, 52.0f, 36.0f, 24.0f, 444.0f, 584.0f, 600.0f);
            l0Ol(canvas, j, fMbj);
            return;
        }
        I0lO(canvas, f11 - 20.0f, 240.0f, fMbj);
        Bitmap bitmap2 = this.f1u;
        if (bitmap2 != null && !bitmap2.isRecycled()) {
            canvas.save();
            mbo(canvas, 960.0f, 960.0f, f11 - 30.0f, 0.53125f);
            OOll(canvas, j, fMbj, 0.0f);
            canvas.restore();
        }
        OlIl(canvas, 360.0f, f11 + 88.0f, f11 + 116.0f, 26.0f, 21.0f, j4, fMbj);
        if (mbn(strArr[2]) && mbn(strArr[3])) {
            return;
        }
        OloI(f11 + 265.0f, 60.0f, 38.0f, 25.0f, f11 + 145.0f, f11 + 395.0f, 640.0f);
        l0Ol(canvas, j, fMbj);
    }

    public final void lIIo() {
        if (oooI()) {
            if (this.f2x == null) {
                this.f2x = new ls2(getContext());
            }
            this.f2x.lOol();
        } else {
            ls2 ls2Var = this.f2x;
            if (ls2Var != null) {
                ls2Var.lloO();
            }
        }
    }

    public final void lIOO(Canvas canvas, float f, float f10, float f11, float f12, float f13) {
        canvas.drawLine(mbk(f, f12, f11), mbq(f10, f12, f11), mbk(f, f13, f11), mbq(f10, f13, f11), this.f2m);
    }

    public final void lIOl(Canvas canvas, float f, boolean z, float f10, float f11, float f12, float f13) {
        Paint paint = this.f12;
        paint.setColor(-16777216);
        paint.setAlpha(Math.round(204.0f * f11));
        canvas.drawCircle(f, 330.0f, 171.0f, paint);
        paint.setAlpha(255);
        float f14 = f11 * 280.0f;
        if (f14 > 0.5f) {
            lIlI(canvas, f, 330.0f, 193.5f, -140.0f, f14, 45.0f, this.f2d.lIlI, Paint.Cap.BUTT);
            lIlI(canvas, f, 330.0f, 221.0f, -140.0f, f14, 3.6f, this.f2d.IllI, Paint.Cap.ROUND);
            float f15 = f11 * 270.0f;
            lIlI(canvas, f, 330.0f, 166.0f, -135.0f, f15, (8.0f * f13) + 9.0f, mbr((0.4f * f13) + 0.28f, this.f2d.IlOl), Paint.Cap.ROUND);
            lIlI(canvas, f, 330.0f, 166.0f, -135.0f, f15, 3.6f, this.f2d.IlOl, Paint.Cap.ROUND);
            if (f11 < 1.0f) {
                IloI(canvas, f, 166.0f, f15 - 135.0f, 1.0f - f11);
            }
        }
        OIOl(f, f12, canvas, z, false);
        float f16 = (f10 * 270.0f) - 135.0f;
        float f17 = f16 - 45.0f;
        float fMax = Math.max(f17, -140.0f);
        float f18 = f16 - fMax;
        if (f18 <= 0.3f || f12 < 1.0f) {
            return;
        }
        float f19 = this.fo == bw.ORIGINAL ? 1.0f : 0.82f;
        if (this.fy == null || this.fz != this.f2d.IIlO) {
            this.fz = this.f2d.IIlO;
            int[] iArr = new int[8];
            float[] fArr = new float[8];
            for (int i = 0; i < 6; i++) {
                iArr[i] = mbr(f1[i] * f19, this.f2d.IIlO);
                fArr[i] = (f0[i] * 45.0f) / 360.0f;
            }
            iArr[6] = 0;
            fArr[6] = 0.126f;
            iArr[7] = 0;
            fArr[7] = 1.0f;
            this.fy = new SweepGradient(0.0f, 0.0f, iArr, fArr);
        }
        Matrix matrix = this.f2p;
        matrix.setRotate(f17 - 90.0f);
        matrix.postTranslate(f, 330.0f);
        this.fy.setLocalMatrix(matrix);
        Paint paint2 = this.fl;
        paint2.setShader(this.fy);
        paint2.setStrokeWidth(45.0f);
        RectF rectF = this.fn;
        rectF.set(f - 193.5f, 136.5f, 193.5f + f, 523.5f);
        canvas.drawArc(rectF, fMax - 90.0f, f18, false, paint2);
        float fMax2 = Math.max(f16 - 22.5f, -140.0f);
        canvas.save();
        float f20 = f16 - fMax2;
        Path path = this.f13;
        path.rewind();
        rectF.set(f - 216.0f, 114.0f, f + 216.0f, 546.0f);
        path.arcTo(rectF, fMax2 - 90.0f, f20, true);
        rectF.set(f - 171.0f, 159.0f, f + 171.0f, 501.0f);
        path.arcTo(rectF, (fMax2 + f20) - 90.0f, -f20, false);
        path.close();
        canvas.clipPath(path);
        OIOl(f, 1.0f, canvas, z, true);
        canvas.restore();
        Paint paint3 = this.f2m;
        paint3.setColor(-218103809);
        paint3.setStrokeWidth(2.2f);
        paint3.setStrokeCap(Paint.Cap.BUTT);
        canvas.drawLine(mbk(f, 171.0f, f16), mbq(330.0f, 171.0f, f16), mbk(f, 216.0f, f16), mbq(330.0f, 216.0f, f16), paint3);
    }

    public final void lIlI(Canvas canvas, float f, float f10, float f11, float f12, float f13, float f14, int i, Paint.Cap cap) {
        Paint paint = this.f2m;
        paint.setColor(i);
        paint.setStrokeWidth(f14);
        paint.setStrokeCap(cap);
        RectF rectF = this.fn;
        rectF.set(f - f11, f10 - f11, f + f11, f10 + f11);
        canvas.drawArc(rectF, f12 - 90.0f, f13, false, paint);
    }

    public final boolean lIll() {
        w00 w00Var;
        return this.f11 && ((w00Var = this.fr) == w00.DIAL || w00Var == w00.RING || w00Var == w00.EMBRACE);
    }

    public final void lOIl(Canvas canvas, float f, boolean z, float f10, float f11, float f12, float f13) {
        int i;
        int i2;
        Paint paint = this.f12;
        paint.setColor(-16777216);
        paint.setAlpha(Math.round(184.0f * f11));
        canvas.drawCircle(f, 330.0f, 165.0f, paint);
        paint.setAlpha(255);
        float f14 = f11 * 270.0f;
        if (f14 > 0.5f) {
            i = -45730;
            lIlI(canvas, f, 330.0f, 173.0f, -135.0f, f14, 7.0f, 704643071, Paint.Cap.ROUND);
            if (f13 > 0.0f) {
                lIlI(canvas, f, 330.0f, 173.0f, -135.0f, 270.0f, (9.0f * f13) + 7.0f, mbr(0.6f * f13, this.f2d.IlOl), Paint.Cap.ROUND);
            }
            if (f11 < 1.0f) {
                IloI(canvas, f, 173.0f, f14 - 135.0f, 1.0f - f11);
            }
            if (z && f14 > 219.375f) {
                Objects.requireNonNull(this.f2d);
                lIlI(canvas, f, 330.0f, 173.0f, 84.375f, f14 - 219.375f, 7.0f, mbr(0.55f, -45730), Paint.Cap.ROUND);
            }
        } else {
            i = -45730;
        }
        float f15 = f10 * 270.0f;
        if (f15 > 0.5f && f12 >= 1.0f) {
            lIlI(canvas, f, 330.0f, 173.0f, -135.0f, f15, (f13 * 8.0f) + 16.0f, mbr((0.35f * f13) + 0.25f, this.f2d.IlOl), Paint.Cap.ROUND);
            lIlI(canvas, f, 330.0f, 173.0f, -135.0f, f15, 7.0f, this.f2d.IlOl, Paint.Cap.ROUND);
        }
        if (f12 >= 1.0f) {
            float f16 = f15 - 135.0f;
            paint.setColor(-1);
            canvas.drawCircle(mbk(f, 173.0f, f16), mbq(330.0f, 173.0f, f16), 6.5f, paint);
        }
        int i3 = z ? 8 : 13;
        Paint paint2 = this.f2m;
        paint2.setStrokeCap(Paint.Cap.BUTT);
        paint2.setStrokeWidth(2.0f);
        paint2.setColor(-1711276033);
        int i4 = 0;
        for (int i5 = 0; i5 <= i3; i5++) {
            float f17 = i5 / i3;
            if (f17 > f12) {
                break;
            }
            lIOO(canvas, f, 330.0f, (f17 * 270.0f) - 135.0f, 184.0f, 191.0f);
        }
        Paint paint3 = this.fu;
        paint3.setTextSize((this.f2n * 15.0f) / 19.0f);
        if (z) {
            while (i4 <= 8) {
                float f18 = i4 / 8.0f;
                if (f18 > f12) {
                    break;
                }
                if (i4 * 1000 >= 7000.0f) {
                    Objects.requireNonNull(this.f2d);
                    i2 = i;
                } else {
                    i2 = -1;
                }
                paint3.setColor(i2);
                paint3.setAlpha(204);
                oIOl(canvas, String.valueOf(i4), f, 330.0f, 201.0f, (f18 * 270.0f) - 135.0f);
                i4 += 2;
            }
        } else {
            int[] iArr = f3;
            while (i4 < 5) {
                int i6 = iArr[i4];
                float f19 = i6 / 260.0f;
                if (f19 > f12) {
                    break;
                }
                paint3.setColor(-1);
                paint3.setAlpha(204);
                oIOl(canvas, String.valueOf(i6), f, 330.0f, 201.0f, (f19 * 270.0f) - 135.0f);
                i4++;
            }
        }
        paint3.setAlpha(255);
    }

    public final float lOOI(long j) {
        w00 w00Var = this.fr;
        float f = (w00Var != w00.DIAL && w00Var != w00.EMBRACE) || oIol() == aw.LYRICS ? 122.0f : 87.0f;
        if (this.f2u == null) {
            return f;
        }
        float fMbj = mbj((j - this.f2y) / 280.0f, 0.0f, 1.0f);
        float f10 = this.f30;
        return se2.lIlI(f, f10, fMbj, f10);
    }

    public final float lOlI(float f, boolean z) {
        float f10 = this.f21[3];
        return z ? f10 - ((2.0f * f10) * f) : kl3.oIOl(f10, 2.0f, f, 180.0f - f10);
    }

    /* JADX WARN: Code duplicated, block: B:103:0x02cb  */
    /* JADX WARN: Code duplicated, block: B:106:0x02d4  */
    /* JADX WARN: Code duplicated, block: B:108:0x02d8  */
    /* JADX WARN: Code duplicated, block: B:110:0x02dc  */
    /* JADX WARN: Code duplicated, block: B:111:0x02f3  */
    /* JADX WARN: Code duplicated, block: B:113:0x02f7  */
    /* JADX WARN: Code duplicated, block: B:114:0x0306  */
    /* JADX WARN: Code duplicated, block: B:119:0x0201 A[EDGE_INSN: B:119:0x0201->B:84:0x0201 BREAK  A[LOOP:0: B:48:0x0153->B:83:0x01f8], SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:121:0x01f8 A[SYNTHETIC] */
    /* JADX WARN: Code duplicated, block: B:45:0x00b8  */
    /* JADX WARN: Code duplicated, block: B:46:0x0133  */
    /* JADX WARN: Code duplicated, block: B:50:0x0157  */
    /* JADX WARN: Code duplicated, block: B:53:0x0161  */
    /* JADX WARN: Code duplicated, block: B:55:0x016e  */
    /* JADX WARN: Code duplicated, block: B:56:0x0171  */
    /* JADX WARN: Code duplicated, block: B:62:0x0182  */
    /* JADX WARN: Code duplicated, block: B:65:0x018b  */
    /* JADX WARN: Code duplicated, block: B:66:0x0193 A[DONT_INVERT] */
    /* JADX WARN: Code duplicated, block: B:67:0x0195  */
    /* JADX WARN: Code duplicated, block: B:68:0x0198  */
    /* JADX WARN: Code duplicated, block: B:71:0x01a1  */
    /* JADX WARN: Code duplicated, block: B:72:0x01a5  */
    /* JADX WARN: Code duplicated, block: B:75:0x01ad  */
    /* JADX WARN: Code duplicated, block: B:76:0x01b0  */
    /* JADX WARN: Code duplicated, block: B:79:0x01d4 A[DONT_INVERT] */
    /* JADX WARN: Code duplicated, block: B:80:0x01d6  */
    /* JADX WARN: Code duplicated, block: B:81:0x01de  */
    /* JADX WARN: Code duplicated, block: B:86:0x0205  */
    /* JADX WARN: Code duplicated, block: B:88:0x0220 A[DONT_INVERT] */
    /* JADX WARN: Code duplicated, block: B:89:0x0222  */
    /* JADX WARN: Code duplicated, block: B:90:0x024c  */
    /* JADX WARN: Code duplicated, block: B:91:0x0295  */
    /* JADX WARN: Code duplicated, block: B:95:0x02b6  */
    public final void lOlO(Canvas canvas, float f, float f10, u00 u00Var, float f11, float f12, float f13) {
        float f14;
        float fLloO;
        float f15;
        float f16;
        float f17;
        boolean z;
        float f18;
        int iRound;
        Paint paint;
        Paint paint2;
        int i;
        String str;
        int i2;
        String strValueOf;
        float f19;
        float f20;
        float f21;
        Paint paint3;
        float f22;
        float f23;
        float f24;
        float f25;
        boolean z2;
        float f26;
        boolean z3;
        int i3;
        float f27;
        float f28;
        int i4;
        Paint paint4;
        int i5;
        s00 s00Var = this.f2d;
        float f29 = 1.0f;
        if (u00Var == u00.BRAKE) {
            if (this.f35 == null) {
                this.f35 = gk2.IOoO(2.0f, 1.0f);
            }
            this.f2d = this.f35;
        }
        float f30 = this.f28.IIlO ? 0.58f : 0.60181f;
        float f31 = u00Var.lOIl;
        float f32 = u00Var.IloI;
        float f33 = f31 - f32;
        int iOrdinal = u00Var.ordinal();
        if (iOrdinal == 0) {
            f14 = this.f1i;
        } else if (iOrdinal != 1) {
            float[] fArr = this.f2k;
            if (iOrdinal == 2) {
                f14 = fArr[0];
            } else if (iOrdinal == 3) {
                f14 = fArr[1];
            } else if (iOrdinal != 4) {
                f14 = iOrdinal != 5 ? fArr[4] : fArr[3];
            } else {
                f14 = fArr[2];
            }
        } else {
            f14 = this.f1m;
        }
        float f34 = f14;
        boolean z4 = u00Var.IlIO;
        float f35 = z4 ? 0.5f : 0.0f;
        if (f11 < 0.0f) {
            if (Float.isNaN(f34)) {
                f15 = f35;
            } else {
                fLloO = lloO((f34 - f32) / f33, 1.0f);
            }
            f16 = f30 * 171.0f;
            f17 = f30 * 216.0f;
            Paint paint5 = this.f12;
            paint5.setColor(-16777216);
            paint5.setAlpha(Math.round(204.0f * f12));
            canvas.drawCircle(f, f10, f16, paint5);
            paint5.setAlpha(255);
            if (f12 > 0.0f) {
                float f36 = f12 * 280.0f;
                z = true;
                lIlI(canvas, f, f10, (f16 + f17) / 2.0f, -140.0f, f36, f17 - f16, this.f2d.lIlI, Paint.Cap.BUTT);
                lIlI(canvas, f, f10, f30 * 221.0f, -140.0f, f36, 2.4f, this.f2d.IllI, Paint.Cap.ROUND);
                float f37 = f30 * 166.0f;
                float f38 = f12 * 270.0f;
                lIlI(canvas, f, f10, f37, -135.0f, f38, 6.0f, mbr(0.3f, this.f2d.IlOl), Paint.Cap.ROUND);
                lIlI(canvas, f, f10, f37, -135.0f, f38, 2.4f, this.f2d.IlOl, Paint.Cap.ROUND);
            } else {
                z = true;
            }
            f18 = u00Var.IIOl;
            iRound = Math.round(f33 / f18);
            paint = this.f2m;
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint2 = this.fu;
            paint2.setTextSize(16.0f);
            i = 0;
            while (i <= iRound) {
                f22 = i;
                f23 = f22 / iRound;
                if (f23 > f12) {
                    break;
                }
                f24 = (f22 * f18) + f32;
                f25 = (f23 * 270.0f) - 135.0f;
                if (i % u00Var.lIOl == 0) {
                    z2 = z;
                } else {
                    z2 = false;
                }
                f26 = u00Var.llOI;
                if (!Float.isNaN(f26) || f24 < f26) {
                    z3 = false;
                } else {
                    z3 = z;
                }
                if (z3) {
                    Objects.requireNonNull(this.f2d);
                    i3 = -45730;
                } else if (z2) {
                    i3 = -1;
                } else {
                    i3 = this.f2d.lOlI;
                }
                paint.setColor(i3);
                if (z2) {
                    f27 = 1.6f;
                } else {
                    f27 = 1.1f;
                }
                paint.setStrokeWidth(f27);
                if (z2) {
                    f28 = 201.0f;
                } else {
                    f28 = 206.0f;
                }
                i4 = i;
                float f39 = f18;
                paint4 = paint2;
                lIOO(canvas, f, f10, f25, f28 * f30, f30 * 212.0f);
                if (i4 % u00Var.OIOl != 0) {
                    if (z3) {
                        Objects.requireNonNull(this.f2d);
                        i5 = -45730;
                    } else {
                        i5 = -1;
                    }
                    paint4.setColor(i5);
                    oIOl(canvas, u00Var.IllI(f24), f, f10, f30 * 187.0f, f25);
                }
                i = i4 + 1;
                f29 = 1.0f;
                paint2 = paint4;
                f18 = f39;
            }
            if (f12 >= f29) {
                f19 = (f15 * 270.0f) - 135.0f;
                f20 = (270.0f * f35) - 135.0f;
                f21 = (f16 + f17) / 2.0f;
                if (Math.abs(f15 - f35) > 0.003f) {
                    paint3 = paint;
                } else if (z4) {
                    lIlI(canvas, f, f10, f21, Math.min(f20, f19), Math.abs(f19 - f20), f17 - f16, mbr(0.7f, this.f2d.IIlO), Paint.Cap.BUTT);
                    paint3 = paint;
                } else {
                    float fMax = Math.max(-140.0f, f19 - 45.0f);
                    float f40 = 0.5f * (f19 - fMax);
                    float f41 = f17 - f16;
                    paint3 = paint;
                    lIlI(canvas, f, f10, f21, fMax, f40, f41, mbr(0.35f, this.f2d.IIlO), Paint.Cap.BUTT);
                    lIlI(canvas, f, f10, f21, fMax + f40, f40, f41, mbr(0.8f, this.f2d.IIlO), Paint.Cap.BUTT);
                }
                paint3.setColor(-218103809);
                paint3.setStrokeWidth(2.2f);
                lIOO(canvas, f, f10, f19, f16, f17);
            }
            this.f2d = s00Var;
            if (f11 >= 0.0f) {
                f34 = (f15 * f33) + f32;
            }
            if (u00Var != u00.G && this.f2v && this.f33) {
                str = "G · 估算";
            } else {
                str = u00Var.o1Ol;
            }
            String str2 = str;
            if (Float.isNaN(f34)) {
                strValueOf = "--";
            } else {
                i2 = u00Var.oIol;
                if (i2 > 0) {
                    strValueOf = String.format(Locale.ROOT, xv.OllO("%.", i2, "f"), Float.valueOf(f34));
                } else if (u00Var == u00.RPM) {
                    strValueOf = String.valueOf(Math.round(f34 / 10.0f) * 10);
                } else {
                    strValueOf = String.valueOf(Math.round(f34));
                }
            }
            llOI(canvas, strValueOf, str2, f, f10, f13);
        }
        fLloO = se2.lIlI(1.0f, f35, f11, f35);
        f15 = fLloO;
        f16 = f30 * 171.0f;
        f17 = f30 * 216.0f;
        Paint paint6 = this.f12;
        paint6.setColor(-16777216);
        paint6.setAlpha(Math.round(204.0f * f12));
        canvas.drawCircle(f, f10, f16, paint6);
        paint6.setAlpha(255);
        if (f12 > 0.0f) {
            float f310 = f12 * 280.0f;
            z = true;
            lIlI(canvas, f, f10, (f16 + f17) / 2.0f, -140.0f, f310, f17 - f16, this.f2d.lIlI, Paint.Cap.BUTT);
            lIlI(canvas, f, f10, f30 * 221.0f, -140.0f, f310, 2.4f, this.f2d.IllI, Paint.Cap.ROUND);
            float f311 = f30 * 166.0f;
            float f312 = f12 * 270.0f;
            lIlI(canvas, f, f10, f311, -135.0f, f312, 6.0f, mbr(0.3f, this.f2d.IlOl), Paint.Cap.ROUND);
            lIlI(canvas, f, f10, f311, -135.0f, f312, 2.4f, this.f2d.IlOl, Paint.Cap.ROUND);
        } else {
            z = true;
        }
        f18 = u00Var.IIOl;
        iRound = Math.round(f33 / f18);
        paint = this.f2m;
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint2 = this.fu;
        paint2.setTextSize(16.0f);
        i = 0;
        while (i <= iRound) {
            f22 = i;
            f23 = f22 / iRound;
            if (f23 > f12) {
                break;
                break;
            }
            f24 = (f22 * f18) + f32;
            f25 = (f23 * 270.0f) - 135.0f;
            if (i % u00Var.lIOl == 0) {
                z2 = z;
            } else {
                z2 = false;
            }
            f26 = u00Var.llOI;
            if (Float.isNaN(f26)) {
                z3 = false;
            } else {
                z3 = false;
            }
            if (z3) {
                Objects.requireNonNull(this.f2d);
                i3 = -45730;
            } else if (z2) {
                i3 = -1;
            } else {
                i3 = this.f2d.lOlI;
            }
            paint.setColor(i3);
            if (z2) {
                f27 = 1.6f;
            } else {
                f27 = 1.1f;
            }
            paint.setStrokeWidth(f27);
            if (z2) {
                f28 = 201.0f;
            } else {
                f28 = 206.0f;
            }
            i4 = i;
            float f313 = f18;
            paint4 = paint2;
            lIOO(canvas, f, f10, f25, f28 * f30, f30 * 212.0f);
            if (i4 % u00Var.OIOl != 0) {
                if (z3) {
                    Objects.requireNonNull(this.f2d);
                    i5 = -45730;
                } else {
                    i5 = -1;
                }
                paint4.setColor(i5);
                oIOl(canvas, u00Var.IllI(f24), f, f10, f30 * 187.0f, f25);
            }
            i = i4 + 1;
            f29 = 1.0f;
            paint2 = paint4;
            f18 = f313;
        }
        if (f12 >= f29) {
            f19 = (f15 * 270.0f) - 135.0f;
            f20 = (270.0f * f35) - 135.0f;
            f21 = (f16 + f17) / 2.0f;
            if (Math.abs(f15 - f35) > 0.003f) {
                paint3 = paint;
            } else if (z4) {
                lIlI(canvas, f, f10, f21, Math.min(f20, f19), Math.abs(f19 - f20), f17 - f16, mbr(0.7f, this.f2d.IIlO), Paint.Cap.BUTT);
                paint3 = paint;
            } else {
                float fMax2 = Math.max(-140.0f, f19 - 45.0f);
                float f42 = 0.5f * (f19 - fMax2);
                float f43 = f17 - f16;
                paint3 = paint;
                lIlI(canvas, f, f10, f21, fMax2, f42, f43, mbr(0.35f, this.f2d.IIlO), Paint.Cap.BUTT);
                lIlI(canvas, f, f10, f21, fMax2 + f42, f42, f43, mbr(0.8f, this.f2d.IIlO), Paint.Cap.BUTT);
            }
            paint3.setColor(-218103809);
            paint3.setStrokeWidth(2.2f);
            lIOO(canvas, f, f10, f19, f16, f17);
        }
        this.f2d = s00Var;
        if (f11 >= 0.0f) {
            f34 = (f15 * f33) + f32;
        }
        if (u00Var != u00.G) {
            str = u00Var.o1Ol;
        } else {
            str = u00Var.o1Ol;
        }
        String str3 = str;
        if (Float.isNaN(f34)) {
            strValueOf = "--";
        } else {
            i2 = u00Var.oIol;
            if (i2 > 0) {
                strValueOf = String.format(Locale.ROOT, xv.OllO("%.", i2, "f"), Float.valueOf(f34));
            } else if (u00Var == u00.RPM) {
                strValueOf = String.valueOf(Math.round(f34 / 10.0f) * 10);
            } else {
                strValueOf = String.valueOf(Math.round(f34));
            }
        }
        llOI(canvas, strValueOf, str3, f, f10, f13);
    }

    public final float lOol(float f, float f10, boolean z) {
        float[] fArr = this.f21;
        return ((fArr[0] + f10) * ((float) Math.sin(Math.toRadians(lOlI(f, z))))) + fArr[2];
    }

    public final void llIO(Canvas canvas, t00 t00Var, boolean z, float f, float f10, float f11, Paint paint) {
        boolean z2 = z && !Float.isNaN(t00Var.OIlI);
        float f12 = t00Var.lOlI;
        float f13 = t00Var.IlOl;
        float f14 = f12 - f13;
        float fLloO = z2 ? lloO(1.0f - ((t00Var.OlIl - f13) / f14), 1.0f) : 2.0f;
        float fLloO2 = z2 ? lloO(1.0f - ((t00Var.OIlI - f13) / f14), 1.0f) : 2.0f;
        IIlO(canvas, z, f, Math.min(f10, fLloO), f11, paint);
        if (z2) {
            IIlO(canvas, z, Math.max(f, fLloO2), f10, f11, paint);
        }
    }

    public final void llOI(Canvas canvas, String str, String str2, float f, float f10, float f11) {
        if (f11 <= 0.0f) {
            return;
        }
        Paint paint = this.fu;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(-1);
        paint.setAlpha(Math.round(255.0f * f11));
        paint.setTextSize(54.0f);
        canvas.drawText(str, f, 14.0f + f10, paint);
        paint.setTextSize(20.0f);
        paint.setAlpha(Math.round(f11 * 191.0f));
        canvas.drawText(str2, f, f10 + 46.0f, paint);
        paint.setAlpha(255);
    }

    public final void o0oO(aw awVar, aw awVar2) {
        if (awVar == awVar2) {
            return;
        }
        aw awVar3 = aw.MAP;
        if (awVar == awVar3 || awVar2 == awVar3 || this.f1s == 0 || getWidth() <= 0 || getVisibility() != 0) {
            this.f2u = null;
            return;
        }
        long jUptimeMillis = SystemClock.uptimeMillis();
        if (this.f2u == null || this.f2y != jUptimeMillis) {
            float fLOOI = lOOI(jUptimeMillis);
            float fMax = (Math.max(900.0f, this.f28.IlOl) / 2.0f) + 32.0f;
            this.f28.getClass();
            this.f28.getClass();
            RectF rectF = new RectF(960.0f - fMax, 0.0f, fMax + 960.0f, 720.0f);
            float width = getWidth() / 1920.0f;
            try {
                boolean z = true;
                Bitmap bitmapCreateBitmap = Bitmap.createBitmap(Math.max(1, (int) Math.ceil(rectF.width() * width)), Math.max(1, (int) Math.ceil(720.0f * width)), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmapCreateBitmap);
                canvas.scale(width, width);
                canvas.translate(-rectF.left, 0.0f);
                long j = this.f1q;
                if (j < 0 || jUptimeMillis - j >= 2600) {
                    z = false;
                }
                O1lO(canvas, jUptimeMillis, z ? (jUptimeMillis - j) / 2600.0f : 1.0f);
                this.f2u = bitmapCreateBitmap;
                this.f2w.set(rectF);
                this.f2y = jUptimeMillis;
                this.f30 = fLOOI;
            } catch (OutOfMemoryError | RuntimeException unused) {
                this.f2u = null;
            }
        }
    }

    public final void o1Ol(Canvas canvas, String str, float f, float f10, float f11, float f12) {
        float f13 = (this.f1d * f) + this.f1c;
        float fLloO = lloO((this.f1j - f13) / this.f1l, 1.0f) * lloO((f13 - this.f1h) / this.f1l, 1.0f);
        if (fLloO <= 0.0f) {
            return;
        }
        float f14 = this.f1f;
        float fMax = (Math.max(0.0f, 1.0f - Math.abs(f)) * (this.f1e - f14)) + f14;
        float f15 = this.f1e;
        float f16 = fMax / f15;
        Paint paint = this.fu;
        paint.setTextSize(f15);
        paint.setColor(-1);
        paint.setAlpha(Math.round(((f11 * 0.5f) + 0.5f) * f10 * 255.0f * fLloO));
        float fMeasureText = paint.measureText(str);
        float f17 = 960.0f - (fMeasureText / 2.0f);
        float f18 = fMeasureText * f16;
        float f19 = this.fk;
        if (f18 > f19) {
            f17 += ((((((960.0f - (f19 / 2.0f)) - f12) - 960.0f) / f16) + 960.0f) - f17) * f11;
        }
        canvas.save();
        canvas.scale(f16, f16, 960.0f, f13);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(str, f17, f13 - ((paint.descent() + paint.ascent()) / 2.0f), paint);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.restore();
    }

    public final void oIOl(Canvas canvas, String str, float f, float f10, float f11, float f12) {
        IloO(mbk(f, f11, f12), mbq(f10, f11, f12), canvas, str);
    }

    public final void oIl1() {
        o0oO(oIol(), mbl(this.f24, null, null));
        Arrays.fill(this.f38, (Object) null);
        this.f39 = SftpATTRS.SSH_FILEXFER_ATTR_EXTENDED;
        this.fb = 0.0f;
        this.f3a = 0.0f;
        this.fg = 0.0f;
        this.ff = 0.0f;
        this.fe = false;
        this.fd = null;
        this.fi = new xh();
    }

    public final aw oIol() {
        if (lIll()) {
            return aw.MAP;
        }
        aw awVar = this.f24;
        String[] strArr = this.f38;
        return mbl(awVar, strArr[2], strArr[3]);
    }

    @Override // android.view.ViewGroup, android.view.View
    public final void onAttachedToWindow() {
        super.onAttachedToWindow();
        IOOl();
        lIIo();
        r00 r00Var = this.f16;
        if (r00Var != null) {
            r00Var.lIlI();
        }
    }

    @Override // android.view.ViewGroup, android.view.View
    public final void onDetachedFromWindow() {
        this.lI1I.IllI();
        removeCallbacks(this.f37);
        this.f2u = null;
        this.f1s = 0L;
        this.f2t = 0L;
        ls2 ls2Var = this.f2x;
        if (ls2Var != null) {
            ls2Var.lloO();
        }
        r00 r00Var = this.f16;
        if (r00Var != null) {
            r00Var.IlOl();
        }
        super.onDetachedFromWindow();
    }

    /* JADX WARN: Failed to calculate best type for var: r0v176 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r0v176 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r0v190 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r0v190 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r0v191 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r0v191 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r0v193 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r0v193 ??, new type: android.graphics.SweepGradient
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r1v61 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r1v61 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r24v1 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v1 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.calculateFromBounds(FixTypesVisitor.java:159)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.setBestType(FixTypesVisitor.java:136)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:241)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /* JADX WARN: Failed to calculate best type for var: r24v1 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v1 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r24v2 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v2 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r24v3 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v3 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r24v4 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v4 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v1 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v1 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v2 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v2 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v3 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v3 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v4 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v4 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v5 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v5 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v6 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v6 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r25v7 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r25v7 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r2v86 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r2v86 ??, new type: android.graphics.Matrix
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r31v2 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r31v2 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r32v3 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r32v3 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r3v31 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r3v31 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r44v0 'this'  ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r44v0 'this'  ??, new type: com.xiaoba.launcher.screencast.ccx1va8aki6zfepw
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r45v0 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r45v0 ??, new type: android.graphics.Canvas
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r4v29 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r4v29 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r5v56 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r5v56 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to calculate best type for var: r6v40 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r6v40 ??, new type: float
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.calculateFromBounds(TypeInferenceVisitor.java:147)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setBestType(TypeInferenceVisitor.java:125)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$2(TypeInferenceVisitor.java:103)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:103)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 7 more
     */
    /* JADX WARN: Failed to set immutable type for var: r44v0 'this'  ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r44v0 'this'  ??, new type: com.xiaoba.launcher.screencast.ccx1va8aki6zfepw
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.applyWithWiderIgnSame(TypeUpdate.java:73)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setImmutableType(TypeInferenceVisitor.java:111)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$1(TypeInferenceVisitor.java:102)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:102)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /* JADX WARN: Failed to set immutable type for var: r45v0 ??
    jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r45v0 ??, new type: android.graphics.Canvas
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.applyWithWiderIgnSame(TypeUpdate.java:73)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.setImmutableType(TypeInferenceVisitor.java:111)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.lambda$runTypePropagation$1(TypeInferenceVisitor.java:102)
    	at java.base/java.util.ArrayList.forEach(ArrayList.java:1511)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.runTypePropagation(TypeInferenceVisitor.java:102)
    	at jadx.core.dex.visitors.typeinference.TypeInferenceVisitor.visit(TypeInferenceVisitor.java:75)
    Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
    	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
    	... 6 more
     */
    /*  JADX ERROR: Types fix failed
        jadx.core.utils.exceptions.JadxRuntimeException: Type update failed for variable: r24v1 ??, new type: float
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:109)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:59)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryPossibleTypes(FixTypesVisitor.java:186)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.deduceType(FixTypesVisitor.java:245)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryDeduceTypes(FixTypesVisitor.java:224)
        	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
        Caused by: java.lang.NullPointerException: Cannot invoke "jadx.core.dex.instructions.args.InsnArg.getType()" because "arg" is null
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.verifyType(TypeUpdate.java:210)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.queueTypeUpdate(TypeUpdate.java:171)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.sameFirstArgListener(TypeUpdate.java:454)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.requestUpdate(TypeUpdate.java:310)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.runUpdate(TypeUpdate.java:124)
        	at jadx.core.dex.visitors.typeinference.TypeUpdate.apply(TypeUpdate.java:91)
        	... 5 more
        */
    @Override // android.view.View
    public final void onDraw(android.graphics.Canvas r45) {
        /*
            Method dump skipped, instruction units count: 3071
            To view this dump add '--comments-level debug' option
        */
        throw new UnsupportedOperationException("Method not decompiled: com.xiaoba.launcher.screencast.ccx1va8aki6zfepw.onDraw(android.graphics.Canvas):void");
    }

    @Override // android.widget.FrameLayout, android.view.ViewGroup, android.view.View
    public final void onLayout(boolean z, int i, int i2, int i3, int i4) {
        super.onLayout(z, i, i2, i3, i4);
        if (this.fp != null) {
            RectF rectF = this.f14;
            int iRound = Math.round(rectF.left);
            int iRound2 = Math.round(rectF.top);
            this.fp.layout(iRound, iRound2, this.f2o + iRound, this.fq + iRound2);
        }
    }

    @Override // android.widget.FrameLayout, android.view.View
    public final void onMeasure(int i, int i2) {
        float fMin;
        float f;
        float f10;
        float f11;
        super.onMeasure(i, i2);
        if (this.fp == null) {
            return;
        }
        int measuredWidth = getMeasuredWidth();
        this.f28.getClass();
        v00 v00Var = this.f28;
        boolean z = v00Var.IIlO;
        w00 w00Var = w00.EMBRACE;
        if (z) {
            f11 = 950.0f;
            if (this.fr == w00Var) {
                fMin = 500.0f;
                f = 300.0f;
                f10 = 270.0f;
            } else {
                fMin = 181.64001f;
                f = 440.0f;
                f10 = 140.0f;
            }
        } else {
            if (this.fr != w00Var) {
                float fMin2 = Math.min(960.0f - v00Var.IllI, v00Var.lIlI - 960.0f);
                this.f28.getClass();
                fMin = Math.min(900.0f, Math.max(1.0f, ((fMin2 - 221.0f) - 8.0f) * 2.0f));
            } else {
                fMin = 900.0f;
            }
            f = 560.0f;
            f10 = 70.0f;
            f11 = 960.0f;
        }
        this.f2o = Math.max(1, Math.round(fMin));
        this.fq = Math.max(1, Math.round(f));
        float f12 = measuredWidth / 1920.0f;
        RectF rectF = this.f14;
        float f13 = fMin / 2.0f;
        rectF.set((f11 - f13) * f12, f10 * f12, (f11 + f13) * f12, (f10 + f) * f12);
        this.f15 = new LinearGradient(rectF.left, 0.0f, rectF.right, 0.0f, new int[]{-16777216, -872415232, 1711276032, 0, 0, 1711276032, -872415232, -16777216}, new float[]{0.0f, 0.04f, 0.1f, 0.2f, 0.8f, 0.9f, 0.96f, 1.0f}, Shader.TileMode.CLAMP);
        this.f2r = new LinearGradient(0.0f, rectF.top, 0.0f, rectF.bottom, new int[]{-16777216, SftpATTRS.SSH_FILEXFER_ATTR_EXTENDED, 0, 0, SftpATTRS.SSH_FILEXFER_ATTR_EXTENDED, -16777216}, new float[]{0.0f, 0.05f, 0.14f, 0.84f, 0.94f, 1.0f}, Shader.TileMode.CLAMP);
        this.fp.measure(View.MeasureSpec.makeMeasureSpec(this.f2o, 1073741824), View.MeasureSpec.makeMeasureSpec(this.fq, 1073741824));
        float measuredWidth2 = getMeasuredWidth() / 1920.0f;
        this.fp.setScaleX(measuredWidth2);
        this.fp.setScaleY(measuredWidth2);
    }

    @Override // android.view.View
    public final void onVisibilityChanged(View view, int i) {
        super.onVisibilityChanged(view, i);
        IOOl();
        if (i != 0) {
            this.lI1I.IllI();
            removeCallbacks(this.f37);
            this.f2u = null;
            this.f1s = 0L;
            this.f2t = 0L;
        }
    }

    @Override // android.view.View
    public final void onWindowVisibilityChanged(int i) {
        super.onWindowVisibilityChanged(i);
        IOOl();
    }

    public final boolean oooI() {
        if (!this.f2v || this.fr != w00.CORNER || !isAttachedToWindow()) {
            return false;
        }
        u00 u00Var = this.f23;
        u00Var.getClass();
        u00 u00Var2 = u00.SPEED;
        u00 u00Var3 = u00.RPM;
        if (!((u00Var == u00Var2 || u00Var == u00Var3) ? false : true)) {
            u00 u00Var4 = this.f2g;
            u00Var4.getClass();
            if (!((u00Var4 == u00Var2 || u00Var4 == u00Var3) ? false : true)) {
                return false;
            }
        }
        return true;
    }

    public void setAmapCenterEnabled(boolean z) {
        if (this.f11 == z) {
            return;
        }
        this.f11 = z;
        this.f2u = null;
        IOOl();
        OIl1();
    }

    public void setAmapSettings(uk0 uk0Var) {
        if (uk0Var == null) {
            uk0Var = uk0.lIlI;
        }
        if (this.f2b.equals(uk0Var)) {
            return;
        }
        this.f2b = uk0Var;
        c6tprukysymbf2 c6tprukysymbf2Var = this.fp;
        if (c6tprukysymbf2Var != null) {
            uk0Var.IllI(c6tprukysymbf2Var);
        }
        OIl1();
    }

    public void setCenter(aw awVar) {
        if (awVar == null || this.f24 == awVar) {
            return;
        }
        aw awVarOIol = oIol();
        String[] strArr = this.f38;
        o0oO(awVarOIol, mbl(awVar, strArr[2], strArr[3]));
        this.f24 = awVar;
        OIl1();
    }

    public void setCornerGauges(u00 u00Var, u00 u00Var2) {
        if (u00Var != null) {
            this.f23 = u00Var;
        }
        if (u00Var2 != null) {
            this.f2g = u00Var2;
        }
        lIIo();
        OIl1();
    }

    @Override // defpackage.bv3
    public void setCover(Bitmap bitmap) {
        Bitmap bitmap2 = this.f1u;
        if (bitmap == bitmap2) {
            this.f20 = -1L;
            return;
        }
        if (bitmap != null || bitmap2 == null) {
            this.f20 = -1L;
            IllI(bitmap);
        } else if (this.f20 < 0) {
            this.f20 = SystemClock.uptimeMillis();
            OIl1();
        }
    }

    public void setGaugeValues(float f, float f10, float f11, float f12, float f13) {
        float[] fArr = {f, f10, f11, f12, f13};
        System.arraycopy(fArr, 0, this.f2i, 0, 5);
        System.arraycopy(fArr, 0, this.f2k, 0, 5);
        OIl1();
    }

    @Override // defpackage.bv3
    public void setKaraoke(ow1 ow1Var) {
        this.fh = ow1Var;
    }

    public void setLayout(v00 v00Var) {
        if (v00Var == null || this.f28 == v00Var) {
            return;
        }
        this.f2u = null;
        this.f28 = v00Var;
        this.fk = v00Var.IlOl;
        requestLayout();
        OIl1();
    }

    public void setLiveSignals(boolean z) {
        if (this.f2v == z) {
            return;
        }
        this.f2v = z;
        lIIo();
    }

    @Override // defpackage.bv3
    public void setLyrics(String str, String str2, String str3, String str4, String str5, float f, int i) {
        o0oO(oIol(), mbl(this.f24, str3, str4));
        String[] strArr = this.f38;
        boolean z = false;
        String str6 = strArr[0];
        strArr[0] = str;
        strArr[1] = str2;
        strArr[2] = str3;
        strArr[3] = str4;
        strArr[4] = str5;
        this.f3a = lloO(f, 1.0f);
        int i2 = this.f39;
        if (i != i2) {
            if (i2 != Integer.MIN_VALUE && i == i2 + 1) {
                z = true;
            }
            this.fe = z;
            if (!z) {
                str6 = null;
            }
            this.fd = str6;
            this.fg = this.ff;
            this.f39 = i;
            this.fc = SystemClock.uptimeMillis();
            this.fb = Math.min(this.fb, this.f3a);
            if (this.f3a < 0.2f) {
                this.fb = 0.0f;
            }
        }
        OIl1();
    }

    @Override // defpackage.bv3
    public /* bridge */ /* synthetic */ void setPlaying(boolean z) {
        super.setPlaying(z);
    }

    public void setRingStyle(boolean z) {
        setStyle(z ? w00.RING : w00.DIAL);
    }

    public void setRpm(float f) {
        float fLloO = lloO(f, 8000.0f);
        this.f1k = fLloO;
        this.f1o.setTarget(fLloO);
        OIl1();
    }

    public void setShowSpeedNumber(boolean z) {
        if (this.f1b == z) {
            return;
        }
        this.f1b = z;
        OIl1();
    }

    public void setSong(String str, String str2) {
        if (str == null) {
            str = HttpUrl.FRAGMENT_ENCODE_SET;
        }
        if (str2 == null) {
            str2 = HttpUrl.FRAGMENT_ENCODE_SET;
        }
        if (str.equals(this.f32) && str2.equals(this.f34)) {
            return;
        }
        oIl1();
        this.f32 = str;
        this.f34 = str2;
        this.f36 = SystemClock.uptimeMillis();
        OIl1();
    }

    @Override // defpackage.bv3
    public void setSong(String str, String str2, ml3 ml3Var) {
        ml3 ml3Var2 = this.fj;
        if (ml3Var2 != null && !eu.lIll(ml3Var2, ml3Var)) {
            oIl1();
        }
        this.fj = ml3Var;
        setSong(str, str2);
    }

    public void setSpeed(float f) {
        this.f1g = lloO(f, 260.0f);
        this.f31 = f;
        OIl1();
    }

    public void setStyle(w00 w00Var) {
        if (w00Var == null || this.fr == w00Var) {
            return;
        }
        this.f2u = null;
        this.fr = w00Var;
        IOOl();
        requestLayout();
        lIIo();
        OIl1();
    }

    public void setTint(bw bwVar) {
        if (bwVar == null) {
            return;
        }
        this.fo = bwVar;
        IlII();
    }
}
