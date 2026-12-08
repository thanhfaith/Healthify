package com.thanhfaith.healthify;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.util.Base64;

import androidx.exifinterface.media.ExifInterface;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class MealImages {
    private static final int MAX_EDGE = 1024;
    private static final int MAX_IMAGE_BYTES = 1024 * 1024;

    private MealImages() {}

    static Bitmap read(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = open(resolver, uri)) {
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("Could not read image bounds");
        }
        int edge = Math.max(bounds.outWidth, bounds.outHeight);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (edge / options.inSampleSize >= 2 * MAX_EDGE) {
            options.inSampleSize *= 2;
        }
        int rotation = 0;
        boolean flipped = false;
        try (InputStream input = open(resolver, uri)) {
            ExifInterface exif = new ExifInterface(input);
            rotation = exif.getRotationDegrees();
            flipped = exif.isFlipped();
        } catch (IOException ignored) {
            // BitmapFactory can decode images without EXIF metadata.
        }
        try (InputStream input = open(resolver, uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            if (bitmap == null) {
                throw new IOException("Could not decode image");
            }
            return normalize(bitmap, rotation, flipped);
        }
    }

    private static InputStream open(ContentResolver resolver, Uri uri) throws IOException {
        InputStream input = resolver.openInputStream(uri);
        if (input == null) {
            throw new IOException("Image unavailable");
        }
        return input;
    }

    static Bitmap normalize(Bitmap bitmap, int rotation, boolean flipped) {
        float scale = Math.min(1f, (float) MAX_EDGE / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        Matrix matrix = new Matrix();
        matrix.postScale(flipped ? -scale : scale, scale);
        matrix.postRotate(rotation);
        Bitmap normalized = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (bitmap != normalized) {
            bitmap.recycle();
        }
        return normalized;
    }

    static String encode(Bitmap bitmap) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (int quality : new int[]{85, 70, 55}) {
            output.reset();
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                    && output.size() <= MAX_IMAGE_BYTES) {
                return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
            }
        }
        throw new IOException("JPEG exceeds payload limit");
    }
}
