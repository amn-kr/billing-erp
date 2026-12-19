/** Team setup › Team: the same Team card as Settings › Team & safety. */
import { useStyles } from '../../lib/useStyles';
import css from '../settings/settings.css?inline';
import { TeamCard } from '../settings/TeamCard';

export function TeamPage() {
  useStyles([css], 'settings');
  return (
    <section id="vTeam">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>Team</h1><span className="pttot">Who can open these books, and what each person does</span></div>
      {/* the card's look is written for the Settings page (#vSet) */}
      <div id="vSet"><TeamCard /></div>
    </section>
  );
}
