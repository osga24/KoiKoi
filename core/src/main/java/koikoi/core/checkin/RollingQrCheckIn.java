package koikoi.core.checkin;

import java.time.Instant;
import java.time.LocalDateTime;

import koikoi.core.event.CheckInType;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.InvalidTicketException;
import koikoi.core.exception.TicketExpiredException;
import koikoi.core.repository.TicketRepository;
import koikoi.core.user.User;

/** 掃描學生的動態 QR code 報到。 */
public class RollingQrCheckIn implements CheckInMethod {
    private final TicketRepository tickets;
    private final RollingCode rollingCode;

    public RollingQrCheckIn(TicketRepository tickets, RollingCode rollingCode) {
        this.tickets = tickets;
        this.rollingCode = rollingCode;
    }

    @Override
    public CheckInType type() {
        return CheckInType.QR;
    }

    @Override
    public boolean isOpen(Event event, LocalDateTime now) {
        return event.isCheckInOpen(now);
    }

    @Override
    public Registration resolve(User operator, Event event, String input, Instant now) {
        RollingCode.Payload payload = RollingCode.parse(input);
        Ticket ticket = tickets.findById(payload.ticketId()).orElseThrow(InvalidTicketException::new);
        // 已報到時直接回報，不再檢查碼
        Registration registration = CheckInMethod.registrationFor(operator, event, ticket.getOwner());
        if (payload.step() <= ticket.getLastUsedStep()
                || !rollingCode.verify(ticket, payload.step(), payload.mac(), now)) {
            throw new TicketExpiredException();
        }
        ticket.markUsed(payload.step());
        // 同一張票同時在兩場活動被掃描時，只有一邊會成功
        if (!tickets.markUsed(ticket, payload.step())) {
            throw new TicketExpiredException();
        }
        return registration;
    }
}
