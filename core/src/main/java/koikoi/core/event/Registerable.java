package koikoi.core.event;

import java.time.LocalDateTime;

import koikoi.core.user.Student;

/** 可以報名的對象。 */
public interface Registerable {
    Registration register(Student student, LocalDateTime now);

    void cancel(Student student, LocalDateTime now);

    boolean isFull();

    int remainingSeats();
}
