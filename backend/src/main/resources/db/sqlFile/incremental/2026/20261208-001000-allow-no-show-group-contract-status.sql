-- Bổ sung trạng thái 'NO_SHOW' vào chk_group_contract_status để đồng bộ với enum GroupContractStatus.NO_SHOW
ALTER TABLE group_contracts DROP CONSTRAINT IF EXISTS chk_group_contract_status;
ALTER TABLE group_contracts ADD CONSTRAINT chk_group_contract_status CHECK (
    status IN (
        'DRAFT',
        'TENTATIVE',
        'DEPOSIT_PAID',
        'ROOMING_LIST_ATTACHED',
        'IN_HOUSE',
        'SETTLED',
        'COMPLETED',
        'CANCELLED_NO_DEPOSIT',
        'CANCELLED',
        'NO_SHOW'
    )
);
