package com.thanhfaith.healthify;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Size;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.functions.FirebaseFunctionsException;
import com.thanhfaith.healthify.JournalDatabase.Dish;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MealCameraActivity extends ComponentActivity {
    static final String UID = "uid";
    static final String DAY = "day";
    static final String SOURCE = "source";
    private static final ExecutorService IMAGE_IO = Executors.newSingleThreadExecutor();

    enum Source {
        CAMERA(R.string.open_camera),
        GALLERY(R.string.analysis_pick_photo),
        TEXT(R.string.analysis_describe);

        final int title;

        Source(int title) {
            this.title = title;
        }

        static Source read(String source) {
            if (GALLERY.name().equals(source)) {
                return GALLERY;
            }
            return TEXT.name().equals(source) ? TEXT : CAMERA;
        }
    }

    private FirebaseAuth auth;
    private String uid;
    private Source source;
    private AnalysisState state;
    private View photoFrame;
    private PreviewView preview;
    private ProcessCameraProvider cameraProvider;
    private Preview previewUseCase;
    private ImageCapture capture;
    private boolean frontCamera;
    private boolean canSwitchCamera;
    private ImageView photo;
    private EditText description;
    private Button action;
    private Button retake;
    private Button switchCamera;
    private TextView status;
    private int previewStatus = R.string.camera_opening;

    private final FirebaseAuth.AuthStateListener sessionListener = auth -> {
        if (!hasSession()) {
            finish();
        }
    };

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    previewStatus = R.string.camera_permission;
                    render();
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> photoPicker = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::readPhoto);

    public static final class AnalysisState extends ViewModel {
        final MutableLiveData<Integer> status = new MutableLiveData<>(0);
        Bitmap bitmap;
        boolean busy;
        boolean askedPermission;
        boolean resultConsumed;
        List<Dish> estimate;
    }

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        uid = getIntent().getStringExtra(UID);
        source = Source.read(getIntent().getStringExtra(SOURCE));
        frontCamera = savedState != null && savedState.getBoolean("frontCamera");
        auth = AccountAuth.configuredInstance(this);
        if (!hasSession()) {
            finish();
            return;
        }
        state = new ViewModelProvider(this).get(AnalysisState.class);
        MainActivity.enableLightSystemBars(this);
        setContentView(R.layout.activity_meal_camera);
        MainActivity.applyInsets(findViewById(R.id.screen));
        TextView title = findViewById(R.id.analysis_title);
        title.setText(source.title);
        ViewCompat.setAccessibilityHeading(title, true);
        photoFrame = findViewById(R.id.analysis_photo_panel);
        preview = findViewById(R.id.camera_preview);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        photo = findViewById(R.id.meal_photo);
        description = findViewById(R.id.analysis_description);
        action = findViewById(R.id.camera_action);
        retake = findViewById(R.id.retake);
        switchCamera = findViewById(R.id.switch_camera);
        status = findViewById(R.id.camera_status);
        findViewById(R.id.analysis_text_panel).setVisibility(source == Source.TEXT ? View.VISIBLE : View.GONE);

        action.setOnClickListener(view -> performAction());
        switchCamera.setOnClickListener(view -> {
            if (canSwitchCamera && !state.busy && state.bitmap == null) {
                if (bindCamera(!frontCamera)) {
                    previewStatus = 0;
                } else {
                    previewStatus = bindCamera(frontCamera)
                            ? R.string.camera_switch_error : R.string.camera_unavailable;
                }
                render();
            }
        });
        retake.setOnClickListener(view -> {
            if (source == Source.GALLERY) {
                choosePhoto();
            } else {
                state.bitmap = null;
                end(0);
            }
        });
        findViewById(R.id.enter_manually)
                .setOnClickListener(view -> returnToJournal(Collections.emptyList()));
        description.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (!state.busy && state.status.getValue() != 0) {
                    end(0);
                }
            }
        });
        state.status.observe(this, message -> {
            if (state.estimate != null && !state.resultConsumed) {
                state.resultConsumed = true;
                returnToJournal(state.estimate);
            } else {
                render();
            }
        });
        if (source == Source.CAMERA) {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else if (!state.askedPermission && savedState == null) {
                state.askedPermission = true;
                cameraPermission.launch(Manifest.permission.CAMERA);
            } else {
                previewStatus = R.string.camera_permission;
            }
        } else if (source == Source.GALLERY && savedState == null) {
            choosePhoto();
        }
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle savedState) {
        savedState.putBoolean("frontCamera", frontCamera);
        super.onSaveInstanceState(savedState);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (hasSession()) {
            auth.addAuthStateListener(sessionListener);
        } else {
            finish();
        }
    }

    @Override
    protected void onStop() {
        if (auth != null) {
            auth.removeAuthStateListener(sessionListener);
        }
        super.onStop();
    }

    private boolean hasSession() {
        return uid != null && auth != null && uid.equals(auth.getUid());
    }

    private void performAction() {
        if (!hasSession() || state.busy) {
            return;
        }
        if (source == Source.TEXT) {
            String text = description.getText().toString().trim();
            if (text.isEmpty()) {
                description.requestFocus();
                description.setError(getString(R.string.analysis_description_required));
                return;
            }
            WindowCompat.getInsetsController(getWindow(), description).hide(WindowInsetsCompat.Type.ime());
            begin(R.string.analysis_pending);
            analyze(text, true);
        } else if (state.bitmap != null) {
            analyzePhoto(state.bitmap);
        } else if (source == Source.GALLERY) {
            choosePhoto();
        } else {
            takePhoto();
        }
    }

    private void choosePhoto() {
        try {
            photoPicker.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        } catch (ActivityNotFoundException error) {
            end(R.string.analysis_image_error);
        }
    }

    private void readPhoto(Uri uri) {
        if (uri == null || !hasSession() || isFinishing()) {
            return;
        }
        state.bitmap = null;
        begin(R.string.capture_pending);
        IMAGE_IO.execute(() -> {
            try {
                Bitmap bitmap = MealImages.read(getContentResolver(), uri);
                runOnUiThread(() -> showPhoto(bitmap));
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> end(R.string.analysis_image_error));
            }
        });
    }

    private void startCamera() {
        var provider = ProcessCameraProvider.getInstance(this);
        provider.addListener(() -> {
            if (isDestroyed() || isFinishing() || !hasSession()) {
                return;
            }
            try {
                cameraProvider = provider.get();
                boolean hasBack = cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
                boolean hasFront = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
                canSwitchCamera = hasBack && hasFront;
                boolean preferFront = hasFront && (frontCamera || !hasBack);
                boolean opened = (hasBack || hasFront) && bindCamera(preferFront);
                if (!opened && canSwitchCamera) {
                    opened = bindCamera(!preferFront);
                }
                previewStatus = opened ? 0 : R.string.camera_unavailable;
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                previewStatus = R.string.camera_unavailable;
            } catch (Exception error) {
                previewStatus = R.string.camera_unavailable;
            }
            render();
        }, ContextCompat.getMainExecutor(this));
    }

    private boolean bindCamera(boolean useFront) {
        if (capture != null) {
            cameraProvider.unbind(previewUseCase, capture);
            capture = null;
        }
        Preview cameraPreview = new Preview.Builder().build();
        cameraPreview.setSurfaceProvider(preview.getSurfaceProvider());
        ImageCapture imageCapture = new ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(new ResolutionSelector.Builder()
                        .setResolutionStrategy(new ResolutionStrategy(new Size(1280, 960),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                        .build())
                .build();
        try {
            CameraSelector selector = useFront
                    ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
            cameraProvider.bindToLifecycle(this, selector, cameraPreview, imageCapture);
        } catch (IllegalArgumentException | IllegalStateException error) {
            return false;
        }
        previewUseCase = cameraPreview;
        capture = imageCapture;
        frontCamera = useFront;
        return true;
    }

    private void takePhoto() {
        if (capture == null) {
            return;
        }
        if (preview.getDisplay() != null) {
            capture.setTargetRotation(preview.getDisplay().getRotation());
        }
        begin(R.string.capture_pending);
        capture.takePicture(IMAGE_IO, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy image) {
                try {
                    Bitmap bitmap = MealImages.normalize(image.toBitmap(),
                            image.getImageInfo().getRotationDegrees(), false);
                    runOnUiThread(() -> showPhoto(bitmap));
                } catch (RuntimeException error) {
                    runOnUiThread(() -> end(R.string.capture_error));
                } finally {
                    image.close();
                }
            }

            @Override
            public void onError(@NonNull ImageCaptureException error) {
                runOnUiThread(() -> end(R.string.capture_error));
            }
        });
    }

    private void showPhoto(Bitmap bitmap) {
        if (!hasSession() || isFinishing()) {
            bitmap.recycle();
            return;
        }
        state.bitmap = bitmap;
        if (source == Source.CAMERA) {
            analyzePhoto(bitmap);
        } else {
            end(0);
        }
    }

    private void analyzePhoto(Bitmap bitmap) {
        begin(R.string.analysis_pending);
        IMAGE_IO.execute(() -> {
            try {
                String encoded = MealImages.encode(bitmap);
                runOnUiThread(() -> analyze(encoded, false));
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> end(R.string.analysis_image_error));
            }
        });
    }

    private void analyze(String input, boolean text) {
        if (!hasSession() || isFinishing()) {
            return;
        }
        MealAnalysis.request(input, text).addOnCompleteListener(task -> {
            if (!hasSession() || isFinishing()) {
                return;
            }
            if (!task.isSuccessful()) {
                Exception cause = task.getException();
                if (cause instanceof com.google.firebase.ai.type.QuotaExceededException) {
                    end(R.string.analysis_quota);
                    return;
                }
                if (cause instanceof java.util.concurrent.TimeoutException
                        || cause instanceof com.google.firebase.ai.type.RequestTimeoutException) {
                    end(R.string.analysis_timeout);
                    return;
                }
                FirebaseFunctionsException.Code code = cause instanceof FirebaseFunctionsException error
                        ? error.getCode() : FirebaseFunctionsException.Code.UNKNOWN;
                end(switch (code) {
                    case DEADLINE_EXCEEDED -> R.string.analysis_timeout;
                    case RESOURCE_EXHAUSTED -> R.string.analysis_quota;
                    default -> R.string.analysis_error;
                });
                return;
            }
            try {
                List<Dish> dishes = task.getResult();
                if (dishes.isEmpty()) {
                    end(R.string.analysis_unrecognized);
                } else {
                    state.estimate = dishes;
                    end(0);
                }
            } catch (IllegalArgumentException error) {
                end(R.string.analysis_error);
            }
        });
    }

    private void begin(int message) {
        state.busy = true;
        state.status.setValue(message);
    }

    private void end(int message) {
        state.busy = false;
        state.status.setValue(message);
    }

    private void render() {
        boolean hasPhoto = state.bitmap != null;
        boolean text = source == Source.TEXT;
        photoFrame.setVisibility(source == Source.CAMERA || hasPhoto ? View.VISIBLE : View.GONE);
        preview.setVisibility(source == Source.CAMERA && !hasPhoto ? View.VISIBLE : View.INVISIBLE);
        photo.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        photo.setImageBitmap(state.bitmap);
        description.setEnabled(!state.busy);
        action.setEnabled(!state.busy && (source != Source.CAMERA || hasPhoto || capture != null));
        int message = state.status.getValue();
        boolean retry = message == R.string.analysis_timeout || message == R.string.analysis_error
                || message == R.string.analysis_quota || message == R.string.analysis_image_error
                || message == R.string.analysis_unrecognized;
        action.setText(text || hasPhoto ? (retry ? R.string.retry : R.string.analyze)
                : source == Source.GALLERY ? R.string.analysis_pick_photo : R.string.capture);
        retake.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        retake.setEnabled(!state.busy);
        retake.setText(source == Source.GALLERY ? R.string.analysis_change_photo : R.string.retake);
        switchCamera.setVisibility(source == Source.CAMERA && canSwitchCamera && !hasPhoto
                ? View.VISIBLE : View.GONE);
        switchCamera.setEnabled(!state.busy);
        switchCamera.setText(frontCamera ? R.string.camera_use_back : R.string.camera_use_front);
        if (message == 0) {
            message = text ? R.string.analysis_text_notice : hasPhoto ? R.string.upload_notice
                    : source == Source.GALLERY ? R.string.analysis_gallery_empty
                    : previewStatus == 0 ? R.string.camera_upload_notice : previewStatus;
        }
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) {
            status.setText(message);
        }
    }

    private void returnToJournal(List<Dish> dishes) {
        if (hasSession() && !isFinishing()) {
            Intent result = new Intent().putExtra(UID, uid)
                    .putExtra(DAY, getIntent().getStringExtra(DAY));
            MealAnalysis.putDishes(result, dishes);
            setResult(RESULT_OK, result);
        }
        finish();
    }
}
