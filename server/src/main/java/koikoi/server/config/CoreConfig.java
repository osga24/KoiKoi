package koikoi.server.config;

import java.time.Clock;
import java.time.ZoneId;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

import com.interaso.webpush.VapidKeys;
import com.interaso.webpush.WebPush;

import koikoi.core.audit.AuditLog;
import koikoi.core.auth.IdentityResolver;
import koikoi.core.auth.LogMailSender;
import koikoi.core.auth.MailSender;
import koikoi.core.auth.OtpStore;
import koikoi.core.checkin.RollingCode;
import koikoi.core.notify.NotificationChannel;
import koikoi.core.repository.AnnouncementRepository;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.SurveyRepository;
import koikoi.core.repository.TicketRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UnitRepository;
import koikoi.core.repository.UserRepository;
import koikoi.core.search.EventMatcher;
import koikoi.core.service.AnnouncementService;
import koikoi.core.service.AuthService;
import koikoi.core.service.CertificateService;
import koikoi.core.service.CheckInService;
import koikoi.core.service.EventFinder;
import koikoi.core.service.EventService;
import koikoi.core.service.SurveyService;
import koikoi.core.service.UnitService;
import koikoi.server.mail.SmtpMailSender;
import koikoi.server.push.PushSubscriptions;
import koikoi.server.push.WebPushChannel;
import tools.jackson.databind.json.JsonMapper;

/** 把 {@code core} 的服務接上 Spring；{@code core} 本身不認得 Spring。 */
@Configuration(proxyBeanMethods = false)
public class CoreConfig {
    public static final ZoneId ZONE = ZoneId.of("Asia/Taipei");

    @Bean
    Clock clock() {
        return Clock.system(ZONE);
    }

    @Bean
    IdentityResolver identityResolver(KoikoiProperties properties) {
        return new IdentityResolver(properties.schoolDomain());
    }

    @Bean
    OtpStore otpStore(Clock clock) {
        return new OtpStore(clock);
    }

    @Bean
    RollingCode rollingCode() {
        return RollingCode.withRandomKey();
    }

    /**
     * 有設定 SMTP（spring.mail.host）就寄信，否則驗證碼印在 log（AUTH-05）。
     * .env 裡留空的 SPRING_MAIL_HOST 也會讓 Spring 建出 JavaMailSender，所以另外看主機名稱有沒有值。
     */
    @Bean
    MailSender koikoiMailSender(ObjectProvider<JavaMailSender> smtp, KoikoiProperties properties,
            @Value("${spring.mail.host:}") String host) {
        JavaMailSender sender = host.isBlank() ? null : smtp.getIfAvailable();
        return sender == null ? new LogMailSender() : new SmtpMailSender(sender, properties.mailFrom());
    }

    @Bean
    AuthService authService(UserRepository users, MemberRepository members, TransactionRunner tx, OtpStore otp,
            IdentityResolver identities, MailSender mail, Clock clock) {
        return new AuthService(users, members, tx, otp, identities, mail, clock);
    }

    @Bean
    UnitService unitService(UnitRepository units, MemberRepository members, TransactionRunner tx,
            IdentityResolver identities, AuditLog audit, Clock clock) {
        return new UnitService(units, members, tx, identities, audit, clock);
    }

    /** 沒設定 VAPID 金鑰時用暫時金鑰（開發模式）。 */
    @Bean
    WebPush webPush(KoikoiProperties properties) {
        KoikoiProperties.Push push = properties.push();
        if (push.publicKey().isBlank() || push.privateKey().isBlank()) {
            LoggerFactory.getLogger(CoreConfig.class).warn("推播使用暫時金鑰，重啟後已開啟的通知會失效");
            return new WebPush(push.subject(), VapidKeys.generate());
        }
        return new WebPush(push.subject(), VapidKeys.fromUncompressedBytes(push.publicKey(), push.privateKey()));
    }

    @Bean
    WebPushChannel webPushChannel(WebPush webPush, PushSubscriptions subscriptions, JsonMapper json) {
        return new WebPushChannel(webPush, subscriptions, json);
    }

    @Bean
    EventService eventService(EventRepository events, UnitRepository units, RegistrationRepository registrations,
            TransactionRunner tx, AuditLog audit, NotificationChannel notifications, Clock clock) {
        return new EventService(events, units, registrations, tx, audit, notifications, clock);
    }

    @Bean
    EventFinder eventFinder(EventService events, EventMatcher matcher, Clock clock, KoikoiProperties properties) {
        return new EventFinder(events, matcher, clock, properties.ai().searchesPerDay());
    }

    @Bean
    SurveyService surveyService(SurveyRepository surveys, EventRepository events,
            RegistrationRepository registrations, TransactionRunner tx, AuditLog audit,
            NotificationChannel notifications, Clock clock) {
        return new SurveyService(surveys, events, registrations, tx, audit, notifications, clock);
    }

    @Bean
    CertificateService certificateService(RegistrationRepository registrations, SurveyRepository surveys,
            UserRepository users, Clock clock) {
        return new CertificateService(registrations, surveys, users, clock);
    }

    @Bean
    AnnouncementService announcementService(AnnouncementRepository announcements, UnitRepository units,
            TransactionRunner tx, AuditLog audit, Clock clock) {
        return new AnnouncementService(announcements, units, tx, audit, clock);
    }

    @Bean
    CheckInService checkInService(EventRepository events, RegistrationRepository registrations,
            TicketRepository tickets, RollingCode rollingCode, TransactionRunner tx, AuditLog audit, Clock clock) {
        return new CheckInService(events, registrations, tickets, rollingCode, tx, audit, clock);
    }
}
