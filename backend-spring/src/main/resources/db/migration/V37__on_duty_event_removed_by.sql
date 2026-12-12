-- V37: on_duty_events.removed_by was referenced by the entity but missing from V34.
ALTER TABLE public.on_duty_events
  ADD COLUMN IF NOT EXISTS removed_by BIGINT;

ALTER TABLE public.on_duty_events
  ADD CONSTRAINT on_duty_event_remover_fk FOREIGN KEY (removed_by)
    REFERENCES public.users(id) ON DELETE SET NULL;
