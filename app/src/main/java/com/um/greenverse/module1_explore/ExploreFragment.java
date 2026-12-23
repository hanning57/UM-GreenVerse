package com.um.greenverse.module1_explore;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.um.greenverse.R;
import com.um.greenverse.core.SessionManager;
import com.um.greenverse.module1_explore.model.CheckInRepository;
import com.um.greenverse.module1_explore.model.EcoSpot;
import com.um.greenverse.module1_explore.model.EcoSpotRepository;
import com.um.greenverse.module1_explore.util.ExploreImageHelper;
import com.um.greenverse.module1_explore.util.GeofenceHelper;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ExploreFragment extends Fragment implements OnMapReadyCallback {

    private GoogleMap mMap;
    private FusedLocationProviderClient fusedLocationClient;
    private final Map<Marker, EcoSpot> markerSpotMap = new HashMap<>();

    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EcoSpot selectedSpot;
    private Location verifiedUserLocation;

    private ImageView ivSpotImage;
    private TextView tvSpotName, tvSpotDescription, tvGpsStatus;
    private Button btnScanGps;

    private ImageView activePreviewImage;
    private Bitmap capturedBitmap;
    private Uri selectedImageUri;

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean fine = result.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false);
                Boolean coarse = result.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false);
                if (Boolean.TRUE.equals(fine) || Boolean.TRUE.equals(coarse)) {
                    enableMyLocationLayer();
                    if (selectedSpot != null) verifyGeofenceForSpot(selectedSpot);
                } else {
                    Toast.makeText(getContext(), "Location permission is required for GPS check-in.", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<Void> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicturePreview(), bitmap -> {
                if (bitmap != null && activePreviewImage != null) {
                    capturedBitmap = bitmap;
                    selectedImageUri = null;
                    activePreviewImage.setImageBitmap(bitmap);
                }
            });

    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null && activePreviewImage != null) {
                    selectedImageUri = uri;
                    capturedBitmap = null;
                    activePreviewImage.setImageURI(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_explore, container, false);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity());
        ivSpotImage = view.findViewById(R.id.iv_spot_image);
        tvSpotName = view.findViewById(R.id.tv_spot_name);
        tvSpotDescription = view.findViewById(R.id.tv_spot_description);
        tvGpsStatus = view.findViewById(R.id.tv_gps_status);
        btnScanGps = view.findViewById(R.id.btn_scan_gps);

        SupportMapFragment mapFragment = (SupportMapFragment) getChildFragmentManager()
                .findFragmentById(R.id.um_eco_map);
        if (mapFragment != null) mapFragment.getMapAsync(this);

        btnScanGps.setOnClickListener(v -> {
            if (selectedSpot == null) {
                tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_warning));
                return;
            }
            if (verifiedUserLocation != null) {
                openNatureSightingDialog(selectedSpot, verifiedUserLocation);
            } else {
                verifyGeofenceForSpot(selectedSpot);
            }
        });

        btnScanGps.setOnLongClickListener(v -> {
            if (selectedSpot == null) return false;
            verifiedUserLocation = GeofenceHelper.createDemoLocation(selectedSpot);
            tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_green));
            tvGpsStatus.setText("GPS Status: Demo mode — simulated on-site (0.0m away)");
            btnScanGps.setText("Check In & Upload Sighting");
            Toast.makeText(getContext(), "Demo location set to " + selectedSpot.getSpotName(), Toast.LENGTH_SHORT).show();
            return true;
        });

        return view;
    }

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        mMap = googleMap;
        enableMyLocationLayer();
        mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(3.1240, 101.6550), 15.2f));

        EcoSpotRepository.fetchEcoSpots(spots -> {
            if (mMap == null || !isAdded()) return;
            markerSpotMap.clear();
            for (EcoSpot spot : spots) {
                Marker marker = mMap.addMarker(new MarkerOptions()
                        .position(new LatLng(spot.getLatitude(), spot.getLongitude()))
                        .title(spot.getSpotName())
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)));
                if (marker != null) markerSpotMap.put(marker, spot);
            }
        });

        mMap.setOnMarkerClickListener(marker -> {
            EcoSpot spot = markerSpotMap.get(marker);
            if (spot != null) showSpotDetails(spot);
            return false;
        });
    }

    private void showSpotDetails(EcoSpot spot) {
        selectedSpot = spot;
        verifiedUserLocation = null;

        tvSpotName.setText(spot.getSpotName());
        tvSpotDescription.setText(spot.getDescription());
        tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_text_secondary));
        tvGpsStatus.setText("Required radius: within " + (int) spot.getRadius() + "m");
        btnScanGps.setEnabled(true);
        btnScanGps.setText("Scan GPS Location");

        String imageName = spot.getImageUrl();
        int resId = (imageName != null && !imageName.isEmpty())
                ? getResources().getIdentifier(imageName, "drawable", requireContext().getPackageName())
                : 0;
        if (resId != 0) {
            ivSpotImage.setImageResource(resId);
            ivSpotImage.setVisibility(View.VISIBLE);
        } else {
            ivSpotImage.setVisibility(View.GONE);
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void enableMyLocationLayer() {
        if (mMap != null && hasLocationPermission()) mMap.setMyLocationEnabled(true);
    }

    @SuppressLint("MissingPermission")
    private void verifyGeofenceForSpot(EcoSpot spot) {
        if (!hasLocationPermission()) {
            locationPermissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            });
            return;
        }

        tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_text_secondary));
        tvGpsStatus.setText("GPS Status: Scanning location...");

        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(location -> {
                    if (!isAdded() || selectedSpot == null || !selectedSpot.getSpotId().equals(spot.getSpotId())) return;
                    if (location == null) {
                        tvGpsStatus.setText("GPS Status: Unable to get signal. Please try again.");
                        return;
                    }

                    float distance = GeofenceHelper.distanceToSpotMeters(location, spot);
                    if (GeofenceHelper.isWithinRadius(location, spot)) {
                        verifiedUserLocation = location;
                        tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_green));
                        tvGpsStatus.setText(String.format(Locale.US, "GPS Status: In range (%.1fm away)", distance));
                        btnScanGps.setText("Check In & Upload Sighting");
                    } else {
                        verifiedUserLocation = null;
                        tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_warning));
                        tvGpsStatus.setText(String.format(Locale.US,
                                "GPS Status: Too far (%.0fm away — must be within %.0fm)", distance, spot.getRadius()));
                        btnScanGps.setText("Scan GPS Location");
                    }
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_warning));
                    tvGpsStatus.setText("GPS Error: " + e.getMessage());
                });
    }

    private void openNatureSightingDialog(EcoSpot spot, Location userLocation) {
        String uid = new SessionManager(requireContext()).getUserId();
        if (uid == null || uid.isEmpty()) {
            Toast.makeText(getContext(), "Please log in first to check in and earn EcoPoints.", Toast.LENGTH_SHORT).show();
            return;
        }

        capturedBitmap = null;
        selectedImageUri = null;

        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.fragment_dialog_nature_sighting, null);

        ((TextView) dialogView.findViewById(R.id.tv_dialog_spot_title)).setText("Check In: " + spot.getSpotName());
        activePreviewImage = dialogView.findViewById(R.id.iv_sighting_preview);
        EditText etCaption = dialogView.findViewById(R.id.et_sighting_caption);
        ProgressBar progressUpload = dialogView.findViewById(R.id.progress_upload);
        Button btnSubmit = dialogView.findViewById(R.id.btn_submit_checkin);

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(dialogView).create();
        dialog.setOnDismissListener(d -> {
            activePreviewImage = null;
            capturedBitmap = null;
            selectedImageUri = null;
        });

        dialogView.findViewById(R.id.btn_take_photo).setOnClickListener(v -> cameraLauncher.launch(null));
        dialogView.findViewById(R.id.btn_pick_gallery).setOnClickListener(v -> galleryLauncher.launch("image/*"));

        btnSubmit.setOnClickListener(v -> {
            if (capturedBitmap == null && selectedImageUri == null) {
                Toast.makeText(getContext(), "Please capture or select a nature sighting photo first.", Toast.LENGTH_SHORT).show();
                return;
            }
            String caption = etCaption.getText().toString().trim();
            if (caption.isEmpty()) caption = "Nature sighting at " + spot.getSpotName();

            btnSubmit.setEnabled(false);
            progressUpload.setVisibility(View.VISIBLE);

            final Bitmap bitmapSnapshot = capturedBitmap;
            final Uri uriSnapshot = selectedImageUri;
            final String finalCaption = caption;

            imageExecutor.execute(() -> {
                String base64 = ExploreImageHelper.encodeToBase64(getContext(), bitmapSnapshot, uriSnapshot);
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    if (base64.isEmpty()) {
                        progressUpload.setVisibility(View.GONE);
                        btnSubmit.setEnabled(true);
                        Toast.makeText(getContext(), "Failed to process image. Please try another photo.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    submitCheckIn(uid, spot, userLocation, base64, finalCaption, dialog, btnSubmit, progressUpload);
                });
            });
        });

        dialog.show();
    }

    private void submitCheckIn(String uid, EcoSpot spot, Location userLocation, String base64Image,
                               String caption, AlertDialog dialog, Button btnSubmit, ProgressBar progressUpload) {
        CheckInRepository.checkDuplicateAndSave(uid, spot, userLocation, base64Image, caption,
                new CheckInRepository.CheckInCallback() {
                    @Override
                    public void onSuccess() {
                        if (!isAdded()) return;
                        progressUpload.setVisibility(View.GONE);
                        dialog.dismiss();
                        verifiedUserLocation = null;
                        tvGpsStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.greenverse_green));
                        tvGpsStatus.setText("Checked in! +" + CheckInRepository.CHECKIN_POINTS_REWARD + " EcoPoints earned.");
                        btnScanGps.setText("Scan GPS Location");
                        Toast.makeText(getContext(),
                                "Check-in logged! +" + CheckInRepository.CHECKIN_POINTS_REWARD + " EcoPoints earned.",
                                Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onAlreadyCheckedIn() {
                        if (!isAdded()) return;
                        progressUpload.setVisibility(View.GONE);
                        btnSubmit.setEnabled(true);
                        Toast.makeText(getContext(),
                                "You have already checked in at " + spot.getSpotName() + " today.",
                                Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String message) {
                        if (!isAdded()) return;
                        progressUpload.setVisibility(View.GONE);
                        btnSubmit.setEnabled(true);
                        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        imageExecutor.shutdown();
    }
}