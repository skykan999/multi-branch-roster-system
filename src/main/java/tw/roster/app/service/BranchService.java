package tw.roster.app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.Branch;
import tw.roster.app.repository.BranchRepository;

import java.util.List;

@Service
public class BranchService {
    private final BranchRepository repository;

    public BranchService(BranchRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<BranchItem> listAll() {
        return repository.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(this::toItem)
                .toList();
    }

    @Transactional(readOnly = true)
    public Long defaultBranchId() {
        return repository.findAllByOrderBySortOrderAscIdAsc().stream()
                .findFirst().map(Branch::getId).orElse(1L);
    }

    @Transactional(readOnly = true)
    public String findNameById(Long branchId) {
        if (branchId == null) return null;
        return repository.findById(branchId).map(Branch::getName).orElse(null);
    }

    @Transactional(readOnly = true)
    public String findLineTargetId(Long branchId) {
        if (branchId == null) return null;
        return repository.findById(branchId).map(Branch::getLineTargetId).orElse(null);
    }

    @Transactional
    public BranchItem create(String name) {
        String trimmed = validateName(name);
        if (repository.existsByName(trimmed)) {
            throw new IllegalArgumentException("分店名稱已存在：" + trimmed);
        }
        int nextOrder = repository.findAllByOrderBySortOrderAscIdAsc().stream()
                .mapToInt(Branch::getSortOrder).max().orElse(0) + 1;
        return toItem(repository.save(new Branch(trimmed, nextOrder)));
    }

    @Transactional
    public BranchItem rename(Long id, String name) {
        String trimmed = validateName(name);
        Branch branch = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到分店資料"));
        if (!branch.getName().equals(trimmed) && repository.existsByName(trimmed)) {
            throw new IllegalArgumentException("分店名稱已存在：" + trimmed);
        }
        branch.rename(trimmed);
        return toItem(repository.save(branch));
    }

    @Transactional
    public BranchItem updateLineTargetId(Long id, String lineTargetId) {
        Branch branch = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("找不到分店資料"));
        if (lineTargetId != null && lineTargetId.trim().length() > 100) {
            throw new IllegalArgumentException("LINE 群組 ID 長度不可超過 100 字");
        }
        branch.updateLineTargetId(lineTargetId);
        return toItem(repository.save(branch));
    }

    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }

    private BranchItem toItem(Branch b) {
        return new BranchItem(b.getId(), b.getName(), b.getSortOrder(), b.getLineTargetId());
    }

    private String validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("分店名稱不可空白");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 40) {
            throw new IllegalArgumentException("分店名稱不可超過 40 字");
        }
        return trimmed;
    }

    public record BranchItem(Long id, String name, int sortOrder, String lineTargetId) { }
}
