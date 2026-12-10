package com.um.greenverse.module3_ecoconnect;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.Timestamp;
import com.um.greenverse.R;
import com.um.greenverse.module3_ecoconnect.model.Event;
import com.um.greenverse.module3_ecoconnect.repository.EventRepository;

public class EcoConnectFragment extends Fragment {

    private EventRepository eventRepository;

    public EcoConnectFragment() {
        // Required empty public constructor
    }

    @Override
    public View onCreateView(
            LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState) {

        return inflater.inflate(
                R.layout.fragment_eco_connect,
                container,
                false
        );
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        eventRepository = new EventRepository();

        Button testButton = view.findViewById(R.id.btnTestSaveEvent);
        TextView resultText = view.findViewById(R.id.tvTestResult);

        testButton.setOnClickListener(v -> {

            testButton.setEnabled(false);
            resultText.setText("Saving event...");

            // Create test event
            Event event = new Event();

            event.setEventName("Test Green Campus Event");
            event.setDescription("This is a test event for Firestore.");
            event.setCategory("Environment");
            event.setOrganiserId("test_organiser");
            event.setVenue("Universiti Malaya");

            Timestamp now = Timestamp.now();

            event.setEventDate(now);
            event.setStartTime(now);
            event.setEndTime(
                    new Timestamp(
                            now.getSeconds() + 3600,
                            now.getNanoseconds()
                    )
            );

            event.setCapacity(50);
            event.setRegisteredCount(0);
            event.setStatus("Published");

            event.setCreatedAt(now);
            event.setUpdatedAt(now);

            // Save event to Firestore
            eventRepository.saveEvent(event)
                    .addOnSuccessListener(unused -> {

                        if (!isAdded()) return;

                        resultText.setText("Event saved successfully!");

                        Toast.makeText(
                                requireContext(),
                                "Firestore Save Successful!",
                                Toast.LENGTH_SHORT
                        ).show();

                        testButton.setEnabled(true);
                    })
                    .addOnFailureListener(e -> {

                        if (!isAdded()) return;

                        resultText.setText(
                                "Save failed: " + e.getMessage()
                        );

                        Toast.makeText(
                                requireContext(),
                                "Firestore Save Failed!",
                                Toast.LENGTH_SHORT
                        ).show();

                        testButton.setEnabled(true);
                    });
        });
    }
}
