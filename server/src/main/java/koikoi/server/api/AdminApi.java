package koikoi.server.api;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.service.UnitService;
import koikoi.core.unit.UnitType;
import koikoi.core.user.User;
import koikoi.server.api.BrowseApi.UnitInfo;

/** 管理員後台（ADM）：單位與主辦者指派。CSV 匯入在 {@link CsvApi}。 */
@RestController
@RequestMapping("/api/admin/units")
public class AdminApi {
    private final UnitService units;

    public AdminApi(UnitService units) {
        this.units = units;
    }

    @GetMapping
    public List<UnitInfo> units(User me) {
        return units.all(me).stream().map(UnitInfo::of).toList();
    }

    @PostMapping
    public UnitInfo create(User me, @RequestBody UnitInput in) {
        return UnitInfo.of(units.create(me, in.name(), in.unitType(), in.description(), in.color()));
    }

    @PutMapping("/{unitId}")
    public UnitInfo update(User me, @PathVariable String unitId, @RequestBody UnitInput in) {
        units.update(me, unitId, in.name(), in.unitType(), in.description(), in.color());
        return UnitInfo.of(units.find(unitId));
    }

    @PutMapping("/{unitId}/active")
    public UnitInfo setActive(User me, @PathVariable String unitId, @RequestBody ActiveInput in) {
        units.setActive(me, unitId, in.active());
        return UnitInfo.of(units.find(unitId));
    }

    @GetMapping("/{unitId}/members")
    public List<Member> members(User me, @PathVariable String unitId) {
        return units.members(me, unitId).stream().map(m -> new Member(m.email(), m.grantedAt())).toList();
    }

    @PostMapping("/{unitId}/members")
    public ResponseEntity<Void> addMember(User me, @PathVariable String unitId, @RequestBody EmailInput in) {
        units.addMember(me, unitId, in.email());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{unitId}/members/{email}")
    public ResponseEntity<Void> removeMember(User me, @PathVariable String unitId, @PathVariable String email) {
        units.removeMember(me, unitId, email);
        return ResponseEntity.noContent().build();
    }

    /** {@code type} 收字串，不認得的值交給 core 回「請選擇單位類型」（422）。 */
    public record UnitInput(String name, String type, String description, String color) {
        UnitType unitType() {
            return UnitType.parse(type).orElse(null);
        }
    }

    public record ActiveInput(boolean active) {
    }

    public record EmailInput(String email) {
    }

    public record Member(String email, LocalDateTime grantedAt) {
    }
}
