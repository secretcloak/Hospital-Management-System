package NotificationsandReminders;

import AppointmentScheduling.Appointment;
import DoctorPatientInteraction.Prescription;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Emails patients about their upcoming appointments and their medication.
 */
public class ReminderService {
    private final Notifiable notifier;
    private final List<Appointment> appointments = new ArrayList<>();
    private final List<Prescription> prescriptions = new ArrayList<>();

    public ReminderService(Notifiable notifier) {
        this.notifier = notifier;
    }

    /**
     * Reminds each patient of their future appointments.
     *
     * @return the number of reminders sent
     */
    public int sendAppointmentReminder() throws NotificationException {
        int sent = 0;
        for (Appointment a : appointments) {
            if (a.getAppointmentTime().isBefore(LocalDateTime.now())) continue;
            notifier.sendNotification("Reminder: appointment " + a.getAppointmentID()
                    + " with Dr. " + a.getDoctor().getName() + " at " + a.getAppointmentTime(),
                    a.getPatient().getContactInfo());
            sent++;
        }
        return sent;
    }

    /**
     * Reminds each patient of their prescribed medication.
     *
     * @return the number of reminders sent
     */
    public int sendMedicationReminder() throws NotificationException {
        int sent = 0;
        for (Prescription p : prescriptions) {
            notifier.sendNotification("Reminder: take " + p.getMedication() + ", " + p.getDosage()
                    + " (" + p.getSchedule() + ")", p.getPatient().getContactInfo());
            sent++;
        }
        return sent;
    }

    public void addAppointment(Appointment appointment) {
        appointments.add(appointment);
    }

    public void addPrescription(Prescription prescription) {
        prescriptions.add(prescription);
    }
}
