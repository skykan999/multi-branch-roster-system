package tw.roster.app.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tw.roster.app.domain.AppSetting;

public interface AppSettingRepository extends JpaRepository<AppSetting, String> {
}
