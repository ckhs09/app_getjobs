package com.getjobs.mobile;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

final class ImageResumeStore {
    private ImageResumeStore() {
    }

    static Uri publish(Context context, File source) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw new IOException("Android 10 及以上才支持自动发送图片简历");
        }
        if (source == null || !source.isFile()) {
            throw new IOException("图片简历文件不存在");
        }
        long now = System.currentTimeMillis();
        String extension = extensionOf(source.getName());
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,
                String.format(Locale.ROOT, "job-assistant-resume-%d%s", now, extension));
        values.put(MediaStore.Images.Media.MIME_TYPE, mimeType(extension));
        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/JobAssistant");
        values.put(MediaStore.Images.Media.DATE_ADDED, now / 1000L);
        values.put(MediaStore.Images.Media.DATE_TAKEN, now);
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = resolver.insert(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values);
        if (uri == null) throw new IOException("无法创建相册图片");
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = resolver.openOutputStream(uri, "w")) {
                if (output == null) throw new IOException("无法写入相册图片");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    output.write(buffer, 0, count);
                }
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, ready, null, null);
            cleanupOldPublishedImages(resolver, uri);
            return uri;
        } catch (IOException error) {
            resolver.delete(uri, null, null);
            throw error;
        } catch (RuntimeException error) {
            resolver.delete(uri, null, null);
            throw error;
        }
    }

    private static void cleanupOldPublishedImages(ContentResolver resolver, Uri keepUri) {
        Cursor cursor = null;
        try {
            String keepId = keepUri.getLastPathSegment();
            Uri collection = MediaStore.Images.Media.getContentUri(
                    MediaStore.VOLUME_EXTERNAL_PRIMARY);
            cursor = resolver.query(
                    collection,
                    new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DISPLAY_NAME + " LIKE ? AND "
                            + MediaStore.Images.Media.RELATIVE_PATH + "=? AND "
                            + MediaStore.Images.Media._ID + "<>?",
                    new String[]{"job-assistant-resume-%",
                            Environment.DIRECTORY_PICTURES + "/JobAssistant/",
                            keepId == null ? "" : keepId},
                    null);
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                resolver.delete(ContentUris.withAppendedId(collection, id), null, null);
            }
        } catch (RuntimeException ignored) {
            // 清理失败不能影响本次图片简历发送。
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static String extensionOf(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        return dot < 0 ? ".jpg" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static String mimeType(String extension) {
        if (".png".equals(extension)) return "image/png";
        if (".webp".equals(extension)) return "image/webp";
        if (".jpeg".equals(extension) || ".jpg".equals(extension)) return "image/jpeg";
        return "image/*";
    }
}
