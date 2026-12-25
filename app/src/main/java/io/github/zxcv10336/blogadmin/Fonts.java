package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

/**
 * 字体来源。
 *
 * 包内自带三款（Noto Sans CJK SC / Noto Serif CJK SC / Noto Sans Mono CJK SC，都裁到 GB 常用字，
 * 每款一个字重），所以文章标题、正文、代码块在任何机型上笔画都一致；
 * 设置里可以切回系统字体，老设备上能省内存，也有人就是喜欢自己刷的字体。
 *
 * 字体文件在 res/font/ 下，通过 ResourcesCompat 取，失败时一律退回系统族，不让界面因为缺字体塌掉。
 */
public final class Fonts {

    public static final String MODE_BUILTIN = "builtin";
    public static final String MODE_SYSTEM = "system";

    /** 0 无衬线 / 1 衬线 / 2 等宽 */
    public static final int SANS = 0;
    public static final int SERIF = 1;
    public static final int MONO = 2;

    private static Typeface sansBuiltin;
    private static Typeface serifBuiltin;
    private static Typeface monoBuiltin;

    private Fonts() {
    }

    public static boolean useSystem(Context c) {
        try {
            return MODE_SYSTEM.equals(Prefs.get(c).fontMode());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 我们发出去的字体记一下出自哪个族，遍历换字时才认得出代码块的等宽、书页的衬线。 */
    private static final java.util.WeakHashMap<Typeface, Integer> ORIGIN =
            new java.util.WeakHashMap<>();

    public static Typeface of(Context c, int kind, boolean bold) {
        Typeface tf;
        if (!useSystem(c)) {
            Typeface base = builtin(c, kind);
            tf = base != null ? (bold ? Typeface.create(base, Typeface.BOLD) : base) : system(kind, bold);
        } else {
            tf = system(kind, bold);
        }
        java.util.WeakHashMap<Typeface, Integer> m = ORIGIN;
        synchronized (m) {
            m.put(tf, kind);
        }
        return tf;
    }

    /** 手机自带的三种族。 */
    private static Typeface system(int kind, boolean bold) {
        if (kind == SERIF) {
            return bold ? Typeface.create(Typeface.SERIF, Typeface.BOLD) : Typeface.SERIF;
        }
        if (kind == MONO) {
            return Typeface.MONOSPACE;
        }
        return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    private static Typeface builtin(Context c, int kind) {
        android.content.Context app = c.getApplicationContext();
        try {
            if (kind == SERIF) {
                if (serifBuiltin == null) {
                    serifBuiltin = ResourcesCompat.getFont(app, R.font.font_serif_sc);
                }
                return serifBuiltin;
            }
            if (kind == MONO) {
                if (monoBuiltin == null) {
                    monoBuiltin = ResourcesCompat.getFont(app, R.font.font_mono_sc);
                }
                return monoBuiltin;
            }
            if (sansBuiltin == null) {
                sansBuiltin = ResourcesCompat.getFont(app, R.font.font_sans_sc);
            }
            return sansBuiltin;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 已挂过监听的容器，避免重复 setOnHierarchyChangeListener 把别人的监听顶掉。 */
    private static final java.util.WeakHashMap<ViewGroup, Boolean> WATCHED =
            new java.util.WeakHashMap<>();

    /**
     * 让后加进来的界面元素也吃到主题字体。
     *
     * 文章正文、说说、评论都是取完数据才往布局里塞的，setContentView 时扫一遍扫不到它们；
     * 这里给每个容器挂上结构变化监听，新子 View 一进来就地换字。
     */
    public static void watch(View root, final int kind) {
        if (!(root instanceof ViewGroup)) return;
        final ViewGroup g = (ViewGroup) root;
        for (int i = 0; i < g.getChildCount(); i++) watch(g.getChildAt(i), kind);
        if (WATCHED.put(g, Boolean.TRUE) != null) return;
        // 列表类控件自己有子 View 生命周期回调，别去抢它们的结构监听，按各自的接口挂
        if (g instanceof androidx.recyclerview.widget.RecyclerView) {
            ((androidx.recyclerview.widget.RecyclerView) g)
                    .addOnChildAttachStateChangeListener(
                            new androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener() {
                                @Override
                                public void onChildViewAttachedToWindow(View view) {
                                    apply(view, kind);
                                    watch(view, kind);
                                    try {
                                        Neue.polish(view);
                                    } catch (Throwable ignored) {
                                    }
                                }

                                @Override
                                public void onChildViewDetachedFromWindow(View view) {
                                }
                            });
            return;
        }
        if (g instanceof android.widget.AdapterView) return;   // 下拉、老列表靠主题默认字体
        g.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                apply(child, kind);
                watch(child, kind);
                // 新塞进来的卡也得按主题重画一遍，不然一屏里一半新一半旧
                try {
                    Neue.polish(child);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
            }
        });
    }

    /** 主题给的字体族：0 无衬线 / 1 衬线 / 2 等宽，由当前主题的 Look 决定。 */
    public static int themeKind(Context c) {
        try {
            return Neue.look(c).font;
        } catch (Throwable t) {
            return SANS;
        }
    }

    /**
     * 把一棵界面树上的字都换成当前来源。原有的粗体、字号、字距都不动，只换字形。
     * 新语汇主题（钢笔/铅印/终端/果冻/留白）另有各自的字体族，那边走 Neue 的 Look，不在这里改。
     */
    public static void apply(View root, int kind) {
        if (root == null) return;
        if (root instanceof TextView) {
            TextView t = (TextView) root;
            Typeface cur = t.getTypeface();
            int style = cur == null ? Typeface.NORMAL : cur.getStyle();
            boolean bold = (style & Typeface.BOLD) != 0;
            // 原来就写明要等宽/衬线的（代码块、引文）保留那个族，否则会被一把抹成黑体
            int own = kind;
            if (cur != null) {
                Integer origin;
                synchronized (ORIGIN) {
                    origin = ORIGIN.get(cur);
                }
                if (origin != null) {
                    own = origin;
                } else if (cur.equals(Typeface.MONOSPACE)) {
                    own = MONO;
                } else if (cur.equals(Typeface.SERIF)) {
                    own = SERIF;
                }
            }
            t.setTypeface(of(t.getContext(), own, bold));
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) apply(g.getChildAt(i), kind);
        }
    }
}
