import { STATUS } from '../util.js';

export function Lamp({ status, size }) {
  const s = STATUS[status] || STATUS.PENDING;
  return <span className={`lamp lamp-${s.cls}`} style={size ? { width: size, height: size } : undefined} aria-hidden="true" />;
}

export function StatusTag({ status }) {
  const s = STATUS[status] || STATUS.PENDING;
  return (
    <span className="tag">
      <Lamp status={status} size={12} />
      {s.label}
    </span>
  );
}
