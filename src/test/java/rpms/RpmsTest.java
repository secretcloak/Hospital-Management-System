package rpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import AppointmentScheduling.Appointment;
import AppointmentScheduling.AppointmentManager;
import ChatVideoConsultation.ChatMessage;
import ChatVideoConsultation.ChatServer;
import DoctorPatientInteraction.Feedback;
import DoctorPatientInteraction.Prescription;
import EmergencyAlertSystem.AlertService;
import EmergencyAlertSystem.EmergencyAlert;
import EmergencyAlertSystem.PanicButton;
import EmergencyAlertSystem.VitalAlert;
import HealthDataHandling.VitalSign;
import HealthDataHandling.VitalsDatabase;
import NotificationsandReminders.Notifiable;
import NotificationsandReminders.NotificationException;
import NotificationsandReminders.ReminderService;
import UserManagement.Administrator;
import UserManagement.Doctor;
import UserManagement.Patient;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RpmsTest {
    /** Records notifications instead of sending them. */
    private static class FakeNotifier implements Notifiable {
        final List<String> sent = new ArrayList<>();

        @Override
        public void sendNotification(String message, String recipient) {
            sent.add(recipient + ": " + message);
        }

        @Override
        public void sendNotification(String message, String recipient, String username, String password) {
            sendNotification(message, recipient);
        }

        @Override
        public boolean requiresCredentials() {
            return false;
        }
    }

    private final Doctor doctor = new Doctor("D1", "Smith", "smith@example.com", "F", LocalDate.now());
    private final Patient patient = new Patient("P1", "John", "john@example.com", "M", LocalDate.of(1990, 1, 1));
    private final Patient other = new Patient("P2", "Jane", "jane@example.com", "F", LocalDate.of(1985, 1, 1));
    private final FakeNotifier notifier = new FakeNotifier();
    private final LocalDateTime tomorrow = LocalDateTime.now().plusDays(1);

    private VitalSign vitals(double heartRate, double bp, double temp, double oxygen) {
        return new VitalSign(patient, heartRate, bp, temp, oxygen, LocalDate.now());
    }

    @Test
    void thresholdsIncludeTheirLimits() {
        assertTrue(EmergencyAlert.isWithinThreshold(vitals(60, 90, 36.1, 95)));
        assertTrue(EmergencyAlert.isWithinThreshold(vitals(100, 140, 37.2, 100)));
        assertFalse(EmergencyAlert.isWithinThreshold(vitals(101, 120, 36.6, 98)));
        assertFalse(EmergencyAlert.isWithinThreshold(vitals(80, 89, 36.6, 98)));
        assertFalse(EmergencyAlert.isWithinThreshold(vitals(80, 120, 37.3, 98)));
        assertFalse(EmergencyAlert.isWithinThreshold(vitals(80, 120, 36.6, 94)));
    }

    @Test
    void onlyAbnormalVitalsSendAnAlert() throws Exception {
        AlertService alerts = new AlertService(notifier, List.of("smith@example.com"));
        new VitalAlert(patient, vitals(80, 120, 36.6, 98), alerts).checkVitals();
        assertEquals(0, notifier.sent.size());
        new VitalAlert(patient, vitals(150, 120, 36.6, 98), alerts).checkVitals();
        assertEquals(1, notifier.sent.size());
        assertTrue(notifier.sent.get(0).contains("HR=150.0"));
    }

    @Test
    void panicButtonSendsOneAlert() throws Exception {
        new PanicButton(patient, doctor, new AlertService(notifier, List.of("smith@example.com"))).pressPanicButton();
        assertEquals(1, notifier.sent.size());
        assertThrows(NotificationException.class,
                () -> new AlertService(notifier, List.of()).sendAlert("nobody to tell"));
    }

    @Test
    void latestVitalsBelongToTheRightPatient() {
        VitalsDatabase db = new VitalsDatabase();
        db.addVitalSign(vitals(70, 120, 36.6, 98));
        db.addVitalSign(vitals(75, 120, 36.6, 98));
        db.addVitalSign(new VitalSign(other, 90, 120, 36.6, 98, LocalDate.now()));
        assertEquals(75, db.getLatestVitalSign("P1").getHeartRate());
        assertEquals(2, db.getVitalSignHistory("P1").size());
    }

    @Test
    void doctorCannotBeBookedTwiceAtTheSameTime() {
        AppointmentManager manager = new AppointmentManager();
        doctor.setAvailableTime(tomorrow);
        patient.scheduleAppointment("A1", tomorrow, doctor, manager);
        assertTrue(doctor.manageAppointment(tomorrow, patient, manager, "approve"));
        other.scheduleAppointment("A2", tomorrow, doctor, manager);
        assertFalse(doctor.manageAppointment(tomorrow, other, manager, "approve"));
        // the same patient asking again is a second booking too
        patient.scheduleAppointment("A3", tomorrow, doctor, manager);
        assertFalse(doctor.manageAppointment(tomorrow, patient, manager, "approve"));
    }

    @Test
    void rejectedRequestDoesNotBlockTheSlot() {
        AppointmentManager manager = new AppointmentManager();
        patient.scheduleAppointment("A1", tomorrow, doctor, manager);
        assertFalse(doctor.manageAppointment(tomorrow, patient, manager, "approve")); // not available yet
        doctor.setAvailableTime(tomorrow);
        other.scheduleAppointment("A2", tomorrow, doctor, manager);
        assertTrue(doctor.manageAppointment(tomorrow, other, manager, "approve"));
    }

    @Test
    void feedbackStaysInThePatientsHistory() {
        doctor.provideFeedback(new Feedback(patient, doctor, LocalDate.now(), "Rest"), patient.getMedicalHistory());
        assertEquals(1, patient.getMedicalHistory().getFeedbacks().size());
        assertTrue(patient.getMedicalHistory().toString().contains("Rest"));
    }

    @Test
    void remindersGoToThePatientsConcerned() throws Exception {
        ReminderService reminders = new ReminderService(notifier);
        reminders.addAppointment(new Appointment("A1", tomorrow, patient, doctor));
        reminders.addAppointment(new Appointment("A0", LocalDateTime.now().minusDays(1), other, doctor));
        reminders.addPrescription(new Prescription("R1", other, "Aspirin", "75 mg", "Once daily"));
        assertEquals(1, reminders.sendAppointmentReminder());
        assertEquals(1, reminders.sendMedicationReminder());
        assertTrue(notifier.sent.get(0).startsWith("john@example.com: "));
        assertTrue(notifier.sent.get(1).startsWith("jane@example.com: "));
    }

    @Test
    void unreadMessagesAreDeliveredOnce() {
        ChatServer server = new ChatServer();
        server.sendMessage(new ChatMessage("P1", "D1", "Feeling dizzy"));
        assertEquals(1, server.getUnreadMessages("D1").size());
        assertEquals(0, server.getUnreadMessages("D1").size());
        assertEquals(1, server.getMessagesBetween("D1", "P1").size());
    }

    @Test
    void joiningDateCanBeChanged() {
        Administrator admin = new Administrator("A", "Admin", "admin@example.com", "F", LocalDate.of(2020, 1, 1));
        admin.setJoiningDate(LocalDate.of(2024, 5, 1));
        assertEquals(LocalDate.of(2024, 5, 1), admin.getJoiningDate());
    }
}
