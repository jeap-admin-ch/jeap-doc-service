package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface DeploymentLogImportJpaRepository extends JpaRepository<DeploymentLogImportEntity, String> {
}
