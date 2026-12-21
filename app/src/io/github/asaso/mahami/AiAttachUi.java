package io.github.asaso.mahami;

import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * واجهة إرفاق الذكاء (0.6.40): لوحة سفلية بتصميم التطبيق بدل حوار منبثق رمادي، وعارض صور داخلي بملء
 * الشاشة (تكبير قرص/نقر مزدوج/سحب، مشاركة، حفظ في المعرض).
 */
final class AiAttachUi {

    interface Listener {
        void onGallery();

        void onCamera();

        void onFile();
    }

    private AiAttachUi() {}

    static void showBottomSheet(final BaseActivity a, final Listener listener) {
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setLayoutDirection(a.layoutDir());
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.surface);
        float r = a.dp(28);
        bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        bg.setStroke(a.dp(1), a.border);
        sheet.setBackground(bg);
        sheet.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(18));

        View handle = new View(a);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(a.muted);
        handleBg.setCornerRadius(a.dp(3));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(a.dp(44), a.dp(5));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle, handleLp);

        TextView title = a.text("إرفاق للذكاء الاصطناعي", 19, a.ink, true);
        LinearLayout.LayoutParams titleLp = a.lpMatchTop(16);
        sheet.addView(title, titleLp);
        TextView subtitle =
                a.text("حتى 5 مرفقات في الرسالة — تُحلَّل ولا تُحفظ في السجل.", 13, a.muted, false);
        sheet.addView(subtitle, a.lpMatchTop(4));

        sheet.addView(
                optionRow(
                        a,
                        "🖼",
                        a.teal,
                        "صورة من المعرض",
                        "اختر صورة أو أكثر ليحللها النموذج",
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                dialog.dismiss();
                                listener.onGallery();
                            }
                        }),
                a.lpMatchTop(18));
        sheet.addView(
                optionRow(
                        a,
                        "📷",
                        a.indigo,
                        "تصوير بالكاميرا",
                        "التقط صورة الآن وأرفقها مباشرة",
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                dialog.dismiss();
                                listener.onCamera();
                            }
                        }),
                a.lpMatchTop(10));
        sheet.addView(
                optionRow(
                        a,
                        "📄",
                        a.amber,
                        "ملف (PDF أو نصي)",
                        "PDF أول 3 صفحات، والنصي يُقرأ محتواه",
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                dialog.dismiss();
                                listener.onFile();
                            }
                        }),
                a.lpMatchTop(10));

        Button cancel = a.secondaryButton("إلغاء", a.muted);
        cancel.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                    }
                });
        sheet.addView(cancel, a.lpMatchTop(16));

        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        dialog.show();
    }

    private static View optionRow(
            final BaseActivity a,
            String icon,
            int color,
            String title,
            String subtitle,
            final View.OnClickListener click) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(a.layoutDir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(a.roundedBorder(a.surfaceAlt, a.border, 18));
        row.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(a.t(title));
        row.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        click.onClick(v);
                    }
                });
        TextView iconView = a.text(icon, 22, color, false);
        iconView.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(BackgroundLogic.withAlpha(color, 40));
        circle.setStroke(a.dp(1), color);
        iconView.setBackground(circle);
        row.addView(iconView, new LinearLayout.LayoutParams(a.dp(52), a.dp(52)));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(a.layoutDir());
        texts.addView(a.text(title, 16, a.ink, true), a.lpMatch());
        texts.addView(a.text(subtitle, 12.5f, a.muted, false), a.lpMatchTop(2));
        LinearLayout.LayoutParams textsLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.setMarginStart(a.dp(14));
        row.addView(texts, textsLp);
        TextView chevron = a.text("‹", 24, a.muted, false);
        row.addView(chevron, a.lpWrap());
        return row;
    }

    // ---------- معرض داخلي كتطبيقات التواصل (0.6.43) ----------

    interface GalleryListener {
        void onPicked(java.util.List<Uri> uris);

        void onCamera();

        void onSystemPicker();
    }

    /**
     * لوحة سفلية بشبكة صور الجهاز داخل التطبيق نفسه: تحديد متعدد بعلامات مرقّمة، زر كاميرا، وتأكيد
     * إرفاق، دون الخروج إلى تطبيق ملفات خارجي.
     */
    static void showGallery(
            final BaseActivity a, final int maxSelect, final GalleryListener listener) {
        final java.util.List<Uri> uris = queryGallery(a);
        final java.util.LinkedHashSet<Uri> selected = new java.util.LinkedHashSet<>();
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setLayoutDirection(a.layoutDir());
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.surface);
        float r = a.dp(28);
        bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        bg.setStroke(a.dp(1), a.border);
        sheet.setBackground(bg);
        sheet.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(14));
        View handle = new View(a);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(a.muted);
        handleBg.setCornerRadius(a.dp(3));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(a.dp(44), a.dp(5));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(handle, handleLp);

        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(a.layoutDir());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = a.text("المعرض", 19, a.ink, true);
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button camera = galleryHeaderButton(a, "📷", "كاميرا", a.teal);
        camera.setContentDescription(a.t("تصوير بالكاميرا"));
        camera.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                        listener.onCamera();
                    }
                });
        header.addView(camera, a.lpWrap());
        Button system = galleryHeaderButton(a, "🗂", "ملفات النظام", a.indigo);
        system.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                        listener.onSystemPicker();
                    }
                });
        LinearLayout.LayoutParams systemLp = a.lpWrap();
        systemLp.setMarginStart(a.dp(8));
        header.addView(system, systemLp);
        sheet.addView(header, a.lpMatchTop(12));

        final Button confirm = a.primaryButton("إرفاق المحددة");
        confirm.setEnabled(false);
        confirm.setAlpha(0.45f);

        if (uris.isEmpty()) {
            TextView empty =
                    a.text("لا صور متاحة هنا. جرّب ملفات النظام أو الكاميرا.", 14, a.muted, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, a.dp(36), 0, a.dp(36));
            sheet.addView(empty, a.lpMatchTop(8));
        } else {
            android.widget.GridView grid = new android.widget.GridView(a);
            grid.setNumColumns(3);
            grid.setHorizontalSpacing(a.dp(3));
            grid.setVerticalSpacing(a.dp(3));
            grid.setStretchMode(android.widget.GridView.STRETCH_COLUMN_WIDTH);
            final android.widget.BaseAdapter adapter =
                    new android.widget.BaseAdapter() {
                        @Override
                        public int getCount() {
                            return uris.size();
                        }

                        @Override
                        public Object getItem(int position) {
                            return uris.get(position);
                        }

                        @Override
                        public long getItemId(int position) {
                            return position;
                        }

                        @Override
                        public View getView(int position, View convertView, ViewGroup parent) {
                            FrameLayout cell =
                                    convertView instanceof FrameLayout
                                            ? (FrameLayout) convertView
                                            : new FrameLayout(a);
                            final Uri uri = uris.get(position);
                            // إعادة استخدام الصورة نفسها عند التحديد
                            // حتى لا يومض المعرض كله (0.6.49).
                            android.widget.ImageView image = null;
                            if (cell.getChildCount() > 0
                                    && cell.getChildAt(0) instanceof android.widget.ImageView
                                    && uri.equals(cell.getChildAt(0).getTag())) {
                                image = (android.widget.ImageView) cell.getChildAt(0);
                                while (cell.getChildCount() > 1) {
                                    cell.removeViewAt(1);
                                }
                            } else {
                                cell.removeAllViews();
                                image = new android.widget.ImageView(a);
                                image.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                                image.setBackgroundColor(a.surfaceAlt);
                                image.setTag(uri);
                                cell.addView(
                                        image,
                                        new FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(118)));
                                loadThumb(a, image, uri);
                            }
                            int order = 0;
                            for (Uri chosen : selected) {
                                order++;
                                if (chosen.equals(uri)) break;
                                if (order == selected.size()) order = 0;
                            }
                            if (selected.contains(uri)) {
                                // إضاءة على حدود الصورة المختارة فقط
                                View shade = new View(a);
                                GradientDrawable border = new GradientDrawable();
                                border.setColor(Color.TRANSPARENT);
                                border.setStroke(a.dp(3), a.teal);
                                shade.setBackground(border);
                                cell.addView(
                                        shade,
                                        new FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT, a.dp(118)));
                                TextView badge =
                                        a.text(String.valueOf(order), 13, Color.WHITE, true);
                                badge.setGravity(Gravity.CENTER);
                                GradientDrawable circle = new GradientDrawable();
                                circle.setShape(GradientDrawable.OVAL);
                                circle.setColor(a.teal);
                                circle.setStroke(a.dp(2), Color.WHITE);
                                badge.setBackground(circle);
                                FrameLayout.LayoutParams badgeLp =
                                        new FrameLayout.LayoutParams(
                                                a.dp(28), a.dp(28), Gravity.TOP | Gravity.END);
                                badgeLp.setMargins(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
                                cell.addView(badge, badgeLp);
                            }
                            cell.setContentDescription(a.t("صورة من المعرض"));
                            return cell;
                        }
                    };
            grid.setAdapter(adapter);
            grid.setOnItemClickListener(
                    new android.widget.AdapterView.OnItemClickListener() {
                        @Override
                        public void onItemClick(
                                android.widget.AdapterView<?> parent,
                                View view,
                                int position,
                                long id) {
                            a.haptic(view);
                            Uri uri = uris.get(position);
                            if (selected.contains(uri)) {
                                selected.remove(uri);
                            } else if (selected.size() < maxSelect) {
                                selected.add(uri);
                            } else {
                                a.toast(
                                        I18n.tf(
                                                a,
                                                "الحد الأقصى %s مرفقات للرسالة.",
                                                String.valueOf(maxSelect)));
                                return;
                            }
                            confirm.setEnabled(!selected.isEmpty());
                            confirm.setAlpha(selected.isEmpty() ? 0.45f : 1f);
                            confirm.setText(
                                    I18n.tf(
                                            a,
                                            "إرفاق المحددة (%s)",
                                            String.valueOf(selected.size())));
                            // تحديث الخلايا الظاهرة فقط بلا وميض:
                            // الصور نفسها معاد استخدامها.
                            android.widget.GridView gridView = (android.widget.GridView) parent;
                            int first = gridView.getFirstVisiblePosition();
                            for (int i = 0; i < gridView.getChildCount(); i++) {
                                adapter.getView(first + i, gridView.getChildAt(i), parent);
                            }
                        }
                    });
            int height =
                    Math.min(
                            a.dp(430),
                            (int) (a.getResources().getDisplayMetrics().heightPixels * 0.55f));
            sheet.addView(
                    grid,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
        }

        confirm.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                        listener.onPicked(new java.util.ArrayList<>(selected));
                    }
                });
        sheet.addView(confirm, a.lpMatchTop(12));
        Button cancel = a.secondaryButton("إلغاء", a.muted);
        cancel.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                    }
                });
        sheet.addView(cancel, a.lpMatchTop(8));

        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        dialog.show();
    }

    /** زر رأس معرض متناسق: أيقونة ونص في قرص واحد. */
    private static Button galleryHeaderButton(
            BaseActivity a, String icon, String label, int color) {
        Button button = a.smallButton(icon + "  " + label, color);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BackgroundLogic.withAlpha(color, 36));
        bg.setCornerRadius(a.dp(999));
        bg.setStroke(a.dp(1), BackgroundLogic.withAlpha(color, 150));
        button.setBackground(bg);
        button.setPadding(a.dp(14), a.dp(6), a.dp(14), a.dp(6));
        button.setTextSize(13.5f);
        return button;
    }

    private static java.util.List<Uri> queryGallery(BaseActivity a) {
        java.util.List<Uri> uris = new java.util.ArrayList<>();
        android.database.Cursor cursor = null;
        try {
            Uri collection =
                    Build.VERSION.SDK_INT >= 29
                            ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            cursor =
                    a.getContentResolver()
                            .query(
                                    collection,
                                    new String[] {MediaStore.Images.Media._ID},
                                    null,
                                    null,
                                    MediaStore.Images.Media.DATE_ADDED + " DESC");
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                while (cursor.moveToNext() && uris.size() < 300) {
                    uris.add(
                            android.content.ContentUris.withAppendedId(
                                    collection, cursor.getLong(idColumn)));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return uris;
    }

    private static void loadThumb(
            final BaseActivity a, final android.widget.ImageView image, final Uri uri) {
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                Bitmap bitmap = null;
                                try {
                                    if (Build.VERSION.SDK_INT >= 29) {
                                        bitmap =
                                                a.getContentResolver()
                                                        .loadThumbnail(
                                                                uri,
                                                                new android.util.Size(
                                                                        a.dp(240), a.dp(240)),
                                                                null);
                                    } else {
                                        java.io.InputStream in =
                                                a.getContentResolver().openInputStream(uri);
                                        BitmapFactory.Options options = new BitmapFactory.Options();
                                        options.inSampleSize = 8;
                                        bitmap = BitmapFactory.decodeStream(in, null, options);
                                        if (in != null) in.close();
                                    }
                                } catch (Exception ignored) {
                                }
                                final Bitmap loaded = bitmap;
                                if (loaded == null) return;
                                a.runOnUiThread(
                                        new Runnable() {
                                            @Override
                                            public void run() {
                                                if (uri.equals(image.getTag())) {
                                                    image.setImageBitmap(loaded);
                                                }
                                            }
                                        });
                            }
                        })
                .start();
    }

    // ---------- عارض الصور الداخلي ----------

    static void showImage(final BaseActivity a, String title, String base64) {
        if (base64 == null) return;
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap != null) showImage(a, title, bitmap);
        } catch (Exception ignored) {
        }
    }

    static void showImage(final BaseActivity a, final String title, final Bitmap bitmap) {
        if (bitmap == null) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setLayoutDirection(a.layoutDir());
        root.setBackgroundColor(Color.BLACK);

        AttachmentViewer.ZoomImageView image = new AttachmentViewer.ZoomImageView(a);
        image.setBitmap(bitmap);
        image.setContentDescription(a.t("صورة") + ": " + title);
        root.addView(
                image,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topBar = bar(a);
        Button close = barButton(a, "✕");
        close.setTextSize(18);
        close.setContentDescription(a.t("إغلاق"));
        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        dialog.dismiss();
                    }
                });
        topBar.addView(close, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
        TextView titleView =
                a.text(title == null ? a.t("صورة مرفقة") : title, 15, Color.WHITE, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topBar.addView(
                titleView,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(
                topBar,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP));

        LinearLayout bottomBar = bar(a);
        bottomBar.setGravity(Gravity.CENTER);
        Button share = barButton(a, "مشاركة");
        share.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        shareImage(a, title, bitmap);
                    }
                });
        bottomBar.addView(share, a.lpWrap());
        Button save = barButton(a, "حفظ في المعرض");
        save.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.haptic(v);
                        saveToGallery(a, title, bitmap);
                    }
                });
        bottomBar.addView(save, a.lpWrap());
        TextView hint = a.text("قرص أو نقر مزدوج للتكبير", 12, 0xFFCBD5E1, false);
        bottomBar.addView(hint, a.lpWrap());
        root.addView(
                bottomBar,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM));

        dialog.setContentView(root);
        dialog.show();
    }

    private static LinearLayout bar(BaseActivity a) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(a.layoutDir());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xB3000000);
        bar.setPadding(a.dp(8), a.dp(6), a.dp(12), a.dp(6));
        return bar;
    }

    private static Button barButton(BaseActivity a, String label) {
        Button button = new Button(a);
        button.setText(a.t(label));
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setAllCaps(false);
        button.setMinHeight(a.dp(48));
        return button;
    }

    private static void shareImage(BaseActivity a, String title, Bitmap bitmap) {
        try {
            File dir = new File(a.getFilesDir(), "attachments");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, "ai-share-" + System.currentTimeMillis() + ".jpg");
            OutputStream out = new FileOutputStream(file);
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
            out.close();
            Uri uri = AttachmentProvider.uriFor(file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/jpeg");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(intent, a.t("مشاركة الصورة")));
        } catch (Exception e) {
            a.toast(a.t("تعذّرت مشاركة الصورة."));
        }
    }

    private static void saveToGallery(BaseActivity a, String title, Bitmap bitmap) {
        try {
            String name =
                    title == null || title.trim().isEmpty()
                            ? "mahami-" + System.currentTimeMillis() + ".jpg"
                            : title.trim();
            if (!name.toLowerCase().endsWith(".jpg")
                    && !name.toLowerCase().endsWith(".jpeg")
                    && !name.toLowerCase().endsWith(".png")) {
                name += ".jpg";
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mahami");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
            }
            Uri uri =
                    a.getContentResolver()
                            .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException();
            OutputStream out = a.getContentResolver().openOutputStream(uri);
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out);
            out.close();
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                a.getContentResolver().update(uri, values, null, null);
            }
            a.toast(a.t("حُفظت الصورة في المعرض."));
        } catch (Exception e) {
            a.toast(a.t("تعذّر حفظ الصورة في المعرض."));
        }
    }
}
